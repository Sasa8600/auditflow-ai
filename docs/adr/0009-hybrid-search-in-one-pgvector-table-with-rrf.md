# 0009. Hybrid search in one pgvector table, fused with Reciprocal Rank Fusion

- **Status:** Accepted
- **Date:** 2026-12-01

## Context
P3 answers questions from the user's invoices. Questions mix meaning ("which supplier charged us for transport?") with exact identifiers ("VAT of invoice 2026/0042", "P.IVA 01234567897"). Pure vector search is weak on exact ids and numbers; pure keyword search misses paraphrases and EN/IT wording. Spring AI's `PgVectorStore` owns a fixed table shape (`id, content, metadata, embedding`) and has no full-text search. Local models must keep working, and switching to a hosted provider must not need a new table.

## Decision
- **One table, `document_chunk`, created by Flyway** (migration in `common`, run by both services; `spring.ai.vectorstore.pgvector.initialize-schema=false`). Spring AI writes the four columns it knows; `tenant_id`, `document_id`, `chunk_index` and `content_tsv` are **generated columns** computed by Postgres from `metadata` and `content`. HNSW index on the embedding, GIN on `content_tsv`, B-tree on `(tenant_id, document_id)`.
- **Two retrievers in parallel:** vector search through the `VectorStore` API with a portable `tenantId` filter expression, and full-text search through `JdbcClient` (`plainto_tsquery` per term, OR-ed, `ts_rank_cd`, text search config `simple` because content is Italian + English and ids must match exactly).
- **Reciprocal Rank Fusion** (`k = 60`) in the framework-free application layer. Each retriever returns `topK × 4` candidates. The API returns both ranks for transparency.
- **RAG via Spring AI's modular `RetrievalAugmentationAdvisor`** with a custom `DocumentRetriever` that calls the hybrid search, so query transformers, augmenters and (later) other advisors compose with it.
- **Embedding dimensions fixed at 768** (`nomic-embed-text`); the provider profile requests 768-dim `text-embedding-3-small` embeddings (`spring.ai.openai.embedding.dimensions`), so one column serves both profiles. A different model with other dimensions needs a new migration + re-index (reset the indexer consumer group).
- **Indexing is its own pipeline step** (`INDEX`, consumer group `ingest-worker-indexer` on `doc.extracted`), idempotent through deterministic chunk ids and delete-then-insert per document.

## Alternatives considered
- **Vector only:** simplest, but misses exact invoice numbers and VAT ids.
- **Weighted score sum:** needs score normalisation between cosine similarity and `ts_rank_cd`, which have unrelated scales; RRF only uses ranks.
- **LLM re-ranker on top:** better ordering, but one more model call per question on a 16 GB machine; can be added later as a `DocumentPostProcessor`.
- **Separate FTS table or Elasticsearch/OpenSearch:** duplicated data and another container; Postgres already has GIN + tsvector.
- **MongoDB Atlas vector search:** would keep one database, but local Atlas is heavier and Postgres gives FTS + vectors + SQL in one engine (ADR 0002).

## Consequences
- ➕ Exact ids and paraphrases both work; one table, one transaction, no sync job.
- ➕ Tenant isolation is enforced in both retrievers (filter expression and `WHERE tenant_id = ?`) and the retriever fails closed without a tenant.
- ➖ The generated columns depend on the metadata keys the indexer writes (`tenantId`, `documentId`, `chunkIndex`): a contract between worker and schema, covered by integration tests.
- ➖ `simple` text search has no stemming ("fattura" ≠ "fatture"); vector search covers that case.
