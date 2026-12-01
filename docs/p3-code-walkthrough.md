# P3 code walkthrough: hybrid RAG with citations

Phase 3 makes the extracted invoices searchable and answerable. The worker indexes every extracted document into pgvector; the API searches it two ways at once (meaning + exact words), fuses the results, and lets the model answer **only** from what was found, with numbered citations. Read it top to bottom with the IDE open.

## 1. The big picture

```
                         INDEX (ingest-worker, group ingest-worker-indexer)
doc.extracted ──▶ DocExtractedListener ──▶ DocumentIndexingService
                                              │ documents + invoices + findings (Mongo), PDF text layer
                                              ▼
                                   InvoiceTextRenderer  (labelled text, one fact per line)
                                              ▼
                                   PgVectorChunkIndex   TokenTextSplitter → delete old chunks → VectorStore.add
                                              │         (embeds with nomic-embed-text, 768 dims)
                                              ▼
                       Postgres document_chunk ──▶ doc.chunked ──▶ status INDEXED

                         SEARCH / ASK (api-service)
POST /api/v1/search ──▶ HybridSearchService ──┬─▶ PgVectorSearchAdapter   (VectorStore, cosine, tenant filter)
                                              ├─▶ PgFullTextSearchAdapter (tsvector, ts_rank_cd)
                                              └─▶ ReciprocalRankFusion ──▶ top-k hits (+ both ranks)

POST /api/v1/ask ──▶ QuestionAnsweringService ──▶ RagAnswerAdapter
                       ChatClient + RetrievalAugmentationAdvisor
                         [RewriteQueryTransformer]  (optional)
                         HybridDocumentRetriever    ──▶ HybridSearchService (same as above)
                         ContextualQueryAugmenter   numbered sources [1]..[n], refusal if none
                       ──▶ answer with [n] markers + citations (cited = true/false)
```

Reading order: `DocumentIndexingService` → `PgVectorChunkIndex` → `V1__document_chunk.sql` → `HybridSearchService` → `ReciprocalRankFusion` → `PgFullTextSearchAdapter` → `RagAnswerAdapter`.

## 2. New classes

| Module / layer | Class | Role |
|---|---|---|
| `common` | `DocChunkedV1` | Event payload: chunks, embedding model, dimensions |
| | `db/migration/V1__document_chunk.sql` | Flyway: table, generated columns, HNSW + GIN indexes |
| worker `domain` | `IndexableDocument`, `IndexResult`, `StoredDocument`, `StoredInvoice` | Plain records for the INDEX step |
| worker `application` | `DocumentIndexingService` | INDEX step: idempotency, load, render, index, publish, status |
| | `InvoiceTextRenderer` | Invoice + findings + PDF text → embeddable text; chunk metadata |
| | `IndexSourceMissingException` | Document/invoice gone → not retryable |
| worker `port/out` | `DocumentCatalog`, `DocumentTextReader`, `ChunkIndex`, `IndexingEventPublisher` | Ports for the step |
| worker `adapter/in/kafka` | `DocExtractedListener` | `doc.extracted` consumer in its own group |
| worker `adapter/out/vector` | `PgVectorChunkIndex`, `IndexingProperties` | Spring AI splitter + vector store |
| worker `adapter/out/llm` | `PdfText`, `PdfDocumentTextReader` | PDF text layer, shared with the P2 extractor |
| worker `adapter/out/mongo` | `MongoDocumentCatalog`, `MongoInvoiceStore#find` | Read back what P1/P2 stored |
| worker `adapter/out/kafka` | `KafkaPipelineEventPublisher` | `doc.extracted` + `doc.chunked` (was `KafkaExtractionEventPublisher`) |
| api `domain/search` | `RankedChunk`, `SearchHit`, `Citation`, `GroundedAnswer` | Search and answer records |
| api `application` | `HybridSearchService`, `ReciprocalRankFusion` | Parallel retrieval + fusion, no framework |
| | `QuestionAnsweringService` | Validation, delegates to the RAG port |
| api `port` | `SearchDocumentsUseCase`, `AskQuestionUseCase`, `VectorSearchPort`, `KeywordSearchPort`, `GroundedAnswerPort` | |
| api `adapter/out/vector` | `PgVectorSearchAdapter`, `PgFullTextSearchAdapter`, `ChunkMetadata` | The two retrievers |
| api `adapter/out/llm` | `RagAnswerAdapter`, `HybridDocumentRetriever`, `RagProperties` | Spring AI modular RAG |
| api `adapter/in/web` | `SearchController`, `AskController` | `POST /api/v1/search`, `POST /api/v1/ask` |
| api `config` | `SearchProperties` | `auditflow.search.*` |

## 3. Flow, step by step

### Indexing (worker)
| # | Where | What happens |
|---|---|---|
| 1 | `DocExtractedListener` | Decodes `doc.extracted`, sets MDC, calls the use case. Group `ingest-worker-indexer`: extraction and indexing have separate offsets, so a slow embedding model never blocks extraction and the index can be rebuilt by resetting this group. |
| 2 | `DocumentIndexingService#index` | `INDEX` already `DONE` → skip. Otherwise count the attempt. |
| 3 | same | Load `documents` (file name, type, path) and the invoice + findings. Missing → `IndexSourceMissingException` → DLQ at once. |
| 4 | same | PDFs only: read the file and get its text layer (`PdfText`, Spring AI `PagePdfDocumentReader`). |
| 5 | `InvoiceTextRenderer` | One labelled fact per line ("Supplier: Rossi …, VAT number (P.IVA) …", "- Line 1: …", "- [HIGH] VAT_TOTAL_MISMATCH …") + PDF text (capped). Metadata: fileName, invoiceNumber, issueDate, supplier. |
| 6 | `PgVectorChunkIndex#replace` | `TokenTextSplitter` (400 tokens), chunk ids = UUID of `documentId:index`, `tenantId/documentId/chunkIndex` added to metadata, `vectorStore.delete(documentId == x)` then `vectorStore.add(chunks)` (embeds in batches, upserts). |
| 7 | Postgres | Generated columns fill `tenant_id`, `document_id`, `chunk_index`, `content_tsv`. |
| 8 | service | Publish `doc.chunked`, mark `INDEX` done, status `INDEXED`. Failure → retry with back-off → `doc.failed` with `step = INDEX` (recoverer looks at the source topic). |

### Search (api)
| # | Where | What happens |
|---|---|---|
| 1 | `SearchController` | Validates `query` (≤ 1000 chars) and `topK` (1..20, default 5); tenant = default tenant until auth (P5). |
| 2 | `HybridSearchService` | Both retrievers in parallel on virtual threads, each asked for `topK × 4` candidates. |
| 3 | `PgVectorSearchAdapter` | `SearchRequest` with `similarityThreshold` 0.3 and filter `tenantId == t` (Spring AI turns it into a JSONPath predicate). Score = 1 − cosine distance. |
| 4 | `PgFullTextSearchAdapter` | Terms → lower-case, punctuation trimmed, EN/IT stop words dropped, max 24. SQL: `plainto_tsquery('simple', ?) || …` (OR), `WHERE tenant_id = ? AND content_tsv @@ q ORDER BY ts_rank_cd`. All values are bind parameters. |
| 5 | `ReciprocalRankFusion` | `score = Σ 1/(60 + rank)`; ranks only, so the two score scales never mix. Result keeps `vectorRank` and `keywordRank`. |

### Ask (api)
| # | Where | What happens |
|---|---|---|
| 1 | `AskController` → `QuestionAnsweringService` | Validates the question, strips it. |
| 2 | `RagAnswerAdapter#answer` | `chatClient.prompt().user(q).advisors(a -> a.param(TENANT_ID, t)).call()`. |
| 3 | `RetrievalAugmentationAdvisor#before` | Builds a `Query` (text + history + advisor context) → optional `RewriteQueryTransformer` → `HybridDocumentRetriever` (reads the tenant from `query.context()`, fails closed without it) → `ContextualQueryAugmenter`. |
| 4 | `ContextualQueryAugmenter` | Sources formatted by `formatSources` as `[n] file …, document …, chunk …` + text into `prompts/rag-answer.st` (cite with [n], don't know if missing, copy numbers exactly, answer in the question's language). No sources → `prompts/rag-no-context.st` makes the model return a fixed EN/IT "not found" sentence. |
| 5 | `RetrievalAugmentationAdvisor#after` | Puts the retrieved documents in the response metadata (`DOCUMENT_CONTEXT`). |
| 6 | `RagAnswerAdapter#citations` | One citation per source, `cited = true` if the answer contains `[n]`, snippet cut to 240 chars. Any failure (model or database) → `LlmUnavailableException` → 503 problem+json. |

## 4. Spring AI features used in P3

| Feature | Where |
|---|---|
| `VectorStore` abstraction, `PgVectorStore` auto-configuration (`spring.ai.vectorstore.pgvector.*`, schema init off) | both services |
| `EmbeddingModel` (Ollama `nomic-embed-text`; OpenAI `text-embedding-3-small` at 768 dims by profile), batch embedding inside `VectorStore.add` | worker |
| ETL: `TokenTextSplitter` (transformer), `PagePdfDocumentReader` (reader), `VectorStore` (writer) | `PgVectorChunkIndex`, `PdfText` |
| `Document` with id, metadata and score | indexing, retrieval, citations |
| Portable metadata filters: `FilterExpressionBuilder` for search (`tenantId`) and delete (`documentId`) | `PgVectorSearchAdapter`, `PgVectorChunkIndex` |
| `SearchRequest` (topK, similarity threshold, filter) | `PgVectorSearchAdapter` |
| Modular RAG: `RetrievalAugmentationAdvisor`, custom `DocumentRetriever`, `ContextualQueryAugmenter` (custom prompt, empty-context prompt, document formatter), `RewriteQueryTransformer` | `RagAnswerAdapter`, `HybridDocumentRetriever` |
| Advisor context params (`advisors(a -> a.param(...))`) → `Query.context()` | tenant propagation |
| `RetrievalAugmentationAdvisor.DOCUMENT_CONTEXT` in `ChatResponseMetadata` | citations |
| `PromptTemplate` from classpath `.st` resources | `prompts/rag-*.st` |
| Provider switch by profile for chat **and** embeddings | `application-local.yml` / `application-provider.yml` |

## 5. Configuration

| Property | Default | Purpose |
|---|---|---|
| `spring.datasource.url` / `POSTGRES_URL` | `jdbc:postgresql://localhost:5432/auditflow` | pgvector database (compose service `postgres`) |
| `spring.ai.vectorstore.pgvector.table-name` / `dimensions` | `document_chunk` / 768 | Must match the Flyway migration |
| `spring.ai.ollama.embedding.model` | `nomic-embed-text` (`OLLAMA_EMBEDDING_MODEL`) | Local embeddings |
| `spring.ai.openai.embedding.dimensions` | 768 (provider profile) | Same column for both providers |
| `auditflow.indexing.chunk-size` / `min-chunk-size-chars` / `max-raw-text-chars` | 400 / 200 / 20000 | Chunking |
| `auditflow.indexing.group-id` | `ingest-worker-indexer` | Indexer consumer group |
| `auditflow.search.candidate-multiplier` / `rrf-k` / `similarity-threshold` | 4 / 60 / 0.3 | Hybrid search |
| `auditflow.rag.top-k` / `rewrite-query` / `snippet-chars` | 5 / false / 240 | RAG |

## 6. Tests

| Test | Type | Covers |
|---|---|---|
| `InvoiceTextRendererTest` | unit | Labels, lines, findings, PDF text cap, metadata |
| `DocumentIndexingServiceTest` | unit (Mockito) | Order (attempt → index → publish → done → INDEXED), XML skips file read, duplicate skip, missing sources not retryable |
| `PgVectorChunkIndexTest` | unit, mocked `VectorStore` | Deterministic ids, tenant metadata, delete-then-add, empty text |
| `IngestPipelineIntegrationTest` | Testcontainers Kafka + Mongo + pgvector | Now also: status `INDEXED`, rows in `document_chunk` with generated `tenant_id`, `doc.chunked` |
| `ReciprocalRankFusionTest`, `HybridSearchServiceTest` | unit | Fusion math, ties, candidate count, error propagation, validation |
| `PgFullTextSearchAdapterTest` | unit | Term extraction (ids kept, stop words dropped, cap), metadata hiding |
| `HybridSearchIntegrationTest` | Testcontainers pgvector (+ Flyway) | Generated columns, exact invoice number ranked first by both retrievers, tenant isolation |
| `RagAnswerAdapterTest` | unit, mocked `ChatModel` | Numbered sources in the prompt, `cited` flags, refusal prompt without sources, query rewrite before retrieval, failures → `LlmUnavailableException`, retriever fails closed without tenant |
| `SearchControllerTest`, `AskControllerTest` | `@WebMvcTest` | JSON shape, 400 on bad input, 503 when the model is down |
| `ArchitectureTest` (both) | ArchUnit | Spring AI allowed only in `adapter.out.llm` and `adapter.out.vector` |

Tests never call a real model: `HashingEmbeddingModel` (test code) hashes words into 768 dims so similar texts get similar vectors, which is enough to test retrieval offline.

## 7. Interview Q&A

**Q: Why hybrid search instead of only vector search?**
Embeddings capture meaning but are weak on exact tokens: an invoice number like `2026/0042` or a VAT id has no "meaning", and nearest neighbours may be another invoice with similar wording. Full-text search nails exact terms but misses paraphrases and EN/IT wording. Running both and fusing gives the best of each; the integration test shows the exact invoice ranked first by both retrievers.

**Q: How does Reciprocal Rank Fusion work and why not average the scores?**
Each list contributes `1 / (k + rank)` per document, summed (k = 60). Cosine similarity (0..1) and `ts_rank_cd` (unbounded) are on different scales, so averaging needs fragile normalisation; RRF uses only ranks, has one parameter, and rewards documents that both retrievers agree on. I ask each retriever for `topK × 4` candidates so agreement below the top-k can still surface.

**Q: How did you combine Spring AI's PgVectorStore with full-text search in one table?**
Flyway owns the table; Spring AI writes only `id, content, metadata, embedding` (schema init off). `tenant_id`, `document_id`, `chunk_index` and `content_tsv` are Postgres generated columns derived from `metadata` and `content`, so there is no second write path and no sync job. GIN indexes the tsvector, HNSW the embedding (ADR 0009).

**Q: How do you guarantee one tenant never sees another tenant's documents?**
Tenant id is written into every chunk's metadata by the indexer. The vector side filters with a portable Spring AI filter expression (`tenantId == t`), the SQL side with `WHERE tenant_id = ?`. The RAG retriever receives the tenant through the advisor context and throws if it is missing (fail closed). An integration test checks isolation. When OAuth2 arrives (P5) the tenant comes from the token instead of config.

**Q: How do you reduce hallucinations and show where the answer came from?**
`ContextualQueryAugmenter` with a custom template: numbered sources, "answer only from the sources, cite [n], say you don't know otherwise, copy numbers exactly". With no sources, a separate template makes the model reply with a fixed "not found" sentence instead of guessing. The retrieved documents come back in the response metadata (`DOCUMENT_CONTEXT`) and become citations; `cited` marks which sources the answer actually referenced. Groundedness is measured with evaluators in P6.

**Q: How is indexing made idempotent and re-runnable?**
A separate step (`INDEX`) tracked in `processing_steps`, chunk ids that are name-based UUIDs of `documentId:chunkIndex` (upsert on conflict), and delete-by-`documentId` before insert so a shorter re-render leaves no stale chunks. Because the indexer has its own consumer group, a new embedding model means: new migration, reset the group's offsets, and the whole index rebuilds from `doc.extracted`.

## 8. Known limits (next phases)
- Only invoices are indexed; policies and contracts (PSD2, vendor terms) need a non-invoice upload path.
- One-shot questions: conversation memory, agents and SSE streaming arrive in P4 (`/chat`).
- No re-ranker yet; a cross-encoder or LLM re-rank would plug in as a `DocumentPostProcessor`.
- `simple` text search has no stemming; embeddings cover morphology.
- Real retrieval quality with `nomic-embed-text` is measured in P6 (golden set).
