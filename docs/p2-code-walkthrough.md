# P2 code walkthrough: extraction and validation

Phase 2 turns a validated upload into a structured, checked invoice. Everything happens in `ingest-worker`, right after the P1 checksum step. Read it top to bottom with the IDE open.

## 1. The big picture

```
doc.ingested ──▶ DocIngestedListener ──▶ IngestedDocumentProcessor
                                             │
                     VALIDATE (P1) ──────────┤  checksum, status VALIDATED
                                             │
                     EXTRACT  (P2) ──────────┤
                                             ▼
                               InvoiceExtractionService
                    ┌──────────────┬─────────┴──────────┬──────────────────────┐
                    ▼              ▼                    ▼                      │
     FatturaPaXmlExtractor   LlmPdfInvoiceExtractor   LlmImageInvoiceExtractor  │  first one whose
     (DOM, no LLM)           text? ──▶ text model     image ──▶ vision model    │  supports() is true
                             scan? ──▶ PDFBox PNG ──▶ vision model             │
                    └──────────────┴─────────┬──────────┴──────────────────────┘
                                             ▼
                                   InvoiceValidator  (Bean Validation + business rules)
                                             │  findings, adjusted confidence
                                             ▼
                     MongoDB invoices + compliance_findings ──▶ Kafka doc.extracted ──▶ status EXTRACTED

Errors: unreadable content ──▶ doc.failed at once · LLM down ──▶ retry 1 s / 4 s / 16 s ──▶ doc.failed
```

Start reading in this order: `application/IngestedDocumentProcessor` → `application/InvoiceExtractionService` → `adapter/out/fatturapa/FatturaPaXmlExtractor` → `adapter/out/llm/StructuredInvoiceClient` → `application/InvoiceValidator`.

## 2. New classes

| Layer | Class | Role |
|---|---|---|
| `domain/invoice` | `Invoice`, `Party`, `InvoiceLine` | Records with Bean Validation annotations (the shape every extractor must produce) |
| | `ExtractionSource` | `FATTURAPA_XML`, `LLM_PDF`, `LLM_VISION` |
| | `ComplianceFinding`, `Severity` | A rule violation: `ruleId`, `INFO/WARN/HIGH`, field, explanation |
| | `RawDocument` | Bytes + file name + MIME type handed to an extractor |
| `application` | `InvoiceExtractionService` | Picks the first extractor that `supports()` the document, validates, adjusts confidence |
| | `InvoiceValidator` | Bean Validation, then totals / VAT rates / tax ids / date rules |
| | `ItalianTaxIds` | Check digits for partita IVA and codice fiscale |
| | `InvoiceExtractionException`, `UnsupportedDocumentException` | Not retryable → DLQ at once |
| | `ExtractionUnavailableException` | Retryable (LLM down, timeout, answer not JSON) |
| `application/port/out` | `InvoiceExtractor`, `InvoiceStore`, `ExtractionEventPublisher` | Ports implemented by adapters |
| `adapter/out/fatturapa` | `FatturaPaXmlExtractor` | Deterministic XML parser, `@Order(HIGHEST_PRECEDENCE)` |
| `adapter/out/llm` | `StructuredInvoiceClient` | The one place that calls Spring AI: prompt templates, options, structured output, mapping |
| | `LlmPdfInvoiceExtractor`, `LlmImageInvoiceExtractor` | Decide text vs vision and build the input |
| | `LlmInvoice` | Structured-output DTO with `@JsonPropertyDescription`s (anti-corruption layer) |
| | `ExtractionProperties` | `auditflow.extraction.*`: vision model, text limits, pages, DPI |
| `adapter/out/mongo` | `MongoInvoiceStore` | `invoices` (`_id = documentId`, `Decimal128` amounts) + `compliance_findings` |
| `adapter/out/kafka` | `KafkaExtractionEventPublisher` (renamed `KafkaPipelineEventPublisher` in P3) | `doc.extracted` v1, waits for the ack |
| `common` | `DocExtractedV1` | Event payload: invoiceId, source, confidence, findings, highFindings |

## 3. Flow, step by step

| # | Where | What happens |
|---|---|---|
| 1 | `IngestedDocumentProcessor#process` | `EXTRACT` already `DONE` → skip (idempotent consumer). Otherwise count the attempt of the first open step **before** reading the file, so a missing file shows up in `attempts`. |
| 2 | same | If `VALIDATE` is not done: checksum (P1), mark it `DONE`, status `VALIDATED`, start the `EXTRACT` attempt. A retry after an LLM failure skips straight to `EXTRACT`. |
| 3 | `InvoiceExtractionService#extract` | Extractors come from Spring sorted by `@Order`; the first whose `supports()` is true wins. None → `UnsupportedDocumentException`. |
| 4a | `FatturaPaXmlExtractor` | Secure DOM parse (no DOCTYPE, no external entities, no XInclude). Matches on local names, so any namespace prefix works. Reads header parties, `DatiGeneraliDocumento`, `DettaglioLinee`; net/VAT from `DatiRiepilogo`; gross from `ImportoTotaleDocumento` (or net + VAT). Confidence `1.0`. |
| 4b | `LlmPdfInvoiceExtractor` | `PagePdfDocumentReader` gives page text; layout spaces are squeezed (tokens). ≥ `min-text-chars` → `fromText`. Less text means a scan: PDFBox renders the first `max-vision-pages` at `render-dpi` to PNG → `fromImages`. |
| 4c | `LlmImageInvoiceExtractor` | JPEG/PNG bytes become a Spring AI `Media` → `fromImages`. |
| 5 | `StructuredInvoiceClient` | `ChatClient` with `defaultSystem(Resource)` and temperature 0. Text: user template with `{fileName}` and `{text}` (clipped to `max-text-chars`). Vision: per-call `ChatOptions.model(vision-model)` + media. `responseEntity(LlmInvoice.class)` with `AdvisorParams.ENABLE_NATIVE_STRUCTURED_OUTPUT` returns both the entity and the `ChatResponse` (model name, logged with latency). |
| 6 | `StructuredInvoiceClient#toDomain` | Maps the DTO: strips `IT` prefixes from VAT numbers into `country`, upper-cases currency, numbers lines, keeps unknown values as `null`, clamps confidence to ≤ 0.95 (default 0.5). |
| 7 | `InvoiceValidator#validate` | Bean Validation first (`SCHEMA_NOTBLANK`, `SCHEMA_PATTERN`, …, all HIGH). If the shape is fine: `NET_TOTAL_MISMATCH`, `VAT_TOTAL_MISMATCH` (HIGH), `GROSS_TOTAL_MISMATCH` (WARN: withholding tax or stamp duty), `VAT_RATE_NOT_STANDARD`, `VAT_NUMBER_INVALID`, `TAX_CODE_INVALID`, `TAX_ID_MISSING`, `ISSUE_DATE_IN_FUTURE`, `CUSTOMER_MISSING`. Tolerance 0.05 for rounding. |
| 8 | `InvoiceValidator#adjustConfidence` | −0.2 per HIGH, −0.05 per WARN finding. |
| 9 | `MongoInvoiceStore#save` | Upsert the invoice by `_id = documentId`; replace its findings. Safe to repeat. |
| 10 | `KafkaExtractionEventPublisher` | `doc.extracted` keyed by documentId, correlation id header, wait for the ack. No ack → exception → retry (step 9 repeats harmlessly). |
| 11 | processor | Mark `EXTRACT` `DONE`, status `EXTRACTED`. |

### Retry and DLQ changes
- `WorkerConfig` adds `InvoiceExtractionException` and `UnsupportedDocumentException` to the not-retryable list: the same bytes fail the same way.
- `DocFailedRecoverer` now reports **which step** failed: if `VALIDATE` is `DONE`, it was `EXTRACT`.
- LLM calls are slow, so the consumer uses `max-poll-records: 10` and `max.poll.interval.ms: 600000`: a batch must finish before Kafka thinks the consumer is dead and rebalances.

## 4. Spring AI features used in P2

| Feature | Where |
|---|---|
| Structured output into a Java record (`BeanOutputConverter` behind `.entity()` / `.responseEntity()`) | `StructuredInvoiceClient#call` |
| Native structured output (JSON schema sent to Ollama `format` / OpenAI `response_format`) via `AdvisorParams.ENABLE_NATIVE_STRUCTURED_OUTPUT` | same |
| `@JsonPropertyDescription` to enrich the generated JSON schema | `LlmInvoice` |
| Multimodal input: `Media` with `MimeType` + `ByteArrayResource` | both LLM extractors |
| Prompt templates from classpath `.st` files, `param(...)` substitution | `resources/prompts/*.st` |
| `defaultSystem` / `defaultOptions` on `ChatClient.Builder`; per-request `ChatOptions` (model override for vision) | `StructuredInvoiceClient` constructor and `fromImages` |
| ETL document reader: `PagePdfDocumentReader` (PDFBox) | `LlmPdfInvoiceExtractor#text` |
| `ChatResponseMetadata` (model actually used) | log line in `call` |
| Provider switch by profile (`spring.ai.model.chat`), same as P1 | `application-local.yml` / `application-provider.yml` of the worker |

## 5. Configuration

| Property | Default (local) | Purpose |
|---|---|---|
| `spring.ai.ollama.chat.model` | `qwen3:8b` (`OLLAMA_CHAT_MODEL`) | Text model for digital PDFs |
| `auditflow.extraction.vision-model` | `qwen2.5vl:7b` (`OLLAMA_VISION_MODEL`); `gpt-4o-mini` with `provider` | Images and scanned PDFs |
| `auditflow.extraction.max-text-chars` | 20000 | Prompt size guard |
| `auditflow.extraction.min-text-chars` | 40 | Below this a PDF counts as scanned |
| `auditflow.extraction.max-vision-pages` / `render-dpi` | 2 / 150 | Cost vs quality for scans |
| `spring.ai.model.embedding` | `none` | The worker does not embed until P3 |

## 6. Tests

| Test | Type | Covers |
|---|---|---|
| `FatturaPaXmlExtractorTest` | unit | Sample FPR12 invoice, person names, missing gross, type/extension detection, XXE rejected, wrong root, missing field, bad numbers/dates |
| `ItalianTaxIdsTest` | unit | Partita IVA and codice fiscale check digits |
| `InvoiceValidatorTest` | unit | Each rule, foreign supplier, schema violations, confidence penalty |
| `LlmExtractorsTest` | unit with mocked `ChatModel` | Digital PDF → text prompt, scanned PDF → rendered PNG + vision model, image → vision, partial JSON, model down / non-JSON → retryable, corrupt PDF → not retryable |
| `IngestedDocumentProcessorTest` | unit (Mockito) | Step order, findings in the event, idempotent skip, checksum before extraction, publish failure leaves the step open, unsupported type |
| `IngestPipelineIntegrationTest` | Testcontainers Kafka + Mongo | FatturaPA → `invoices` + `doc.extracted` + duplicate ignored; wrong VAT → finding; non-invoice XML → DLQ at `EXTRACT` (1 attempt); P1 DLQ paths |
| `ArchitectureTest` | ArchUnit | New rule: only `adapter.out.llm` may use Spring AI or PDFBox |

The real model is not called in CI. To try it on the Mac mini: `ollama pull qwen2.5vl:7b`, start the stack, upload a PDF and a photo (README "Try it").

## 7. Interview Q&A

**Q: Why not use the LLM for every invoice?**
FatturaPA is already structured XML: a parser is exact, instant and free, while a local model can misread digits and takes seconds. The LLM is the fallback for PDFs and images only. It is a strategy pattern behind an `InvoiceExtractor` port, ordered so the deterministic extractor wins when it applies (ADR 0008).

**Q: How do you get reliable JSON out of an LLM?**
Spring AI structured output: `responseEntity(LlmInvoice.class)` generates a JSON schema from the record (with `@JsonPropertyDescription` hints) and converts the answer back. With `ENABLE_NATIVE_STRUCTURED_OUTPUT` the schema goes to the model's native JSON mode (Ollama `format`, OpenAI `response_format`), so the model is constrained instead of only instructed. Temperature 0 makes it repeatable. Then I never trust it: the DTO is mapped defensively, and the same validator runs as for XML.

**Q: How do you handle scanned PDFs and photos?**
If `PagePdfDocumentReader` finds almost no text, it is a scan: PDFBox renders the first pages to PNG and they go as `Media` to a vision model, chosen by config (`qwen2.5vl` locally, `gpt-4o-mini` on the provider profile). Photos go straight to the vision model. Page count and DPI are capped for cost and memory.

**Q: What does validation check, and why findings instead of exceptions?**
Bean Validation for shape, then business rules: line totals vs taxable amount, VAT per line vs VAT total, net + VAT vs amount due, Italian VAT rates, partita IVA and codice fiscale check digits, future dates. An invoice with a wrong total is still a real invoice: the user (and the P4 compliance agent) needs to see the problem, so it becomes a stored finding and lowers the confidence instead of failing the pipeline.

**Q: Which errors are retried?**
Classification by exception type in `DefaultErrorHandler`: content errors (malformed XML, not an invoice, corrupt PDF, unsupported type) go straight to `doc.failed` because retrying cannot help. LLM or network problems are retried with 1 s / 4 s / 16 s back-off. The recoverer reports the failed step, and since each step is tracked, a retry skips the checksum step that already passed.

**Q: What about prompt injection from a malicious PDF?**
The document text is wrapped in `<document>` tags and the system prompt says to treat it as data. More importantly, the model has no tools here and its output is a typed record that is validated; the worst case is a wrong field, which the validator flags. P5 adds a PII-redaction advisor before any hosted provider sees the text.

## 8. Known limits (next phases)
- Lot invoices (several `FatturaElettronicaBody`) store only the first body; signed `.p7m` files are not unwrapped yet.
- No REST endpoint for invoices yet (`GET /invoices`, `/invoices/{id}/findings` come with the agents in P4).
- Extraction quality of the local vision model is not measured yet: golden set + evaluators in P6.
- Chunking and embedding of the extracted text start in P3 (`doc.extracted` is the trigger).
