# P1 code walkthrough: upload → Kafka → MongoDB

A guided tour of what Phase 1 implements, in the order a request travels through the code. Read it top to bottom with the IDE open.

## 1. The big picture

```
client ──multipart──▶ api-service ──▶ local disk (raw file)
                          │      └──▶ MongoDB documents  (status RECEIVED)
                          └─────────▶ Kafka doc.ingested (JSON envelope, key = documentId)
                                              │
                                              ▼
                                       ingest-worker ──▶ re-hash file, compare SHA-256
                                              │   ├─ ok   ──▶ documents.status = VALIDATED
                                              │   └─ fail ──▶ retry 1s/4s/16s ──▶ doc.failed (DLQ), status = FAILED
                                              └─────────▶ processing_steps (idempotency + attempts)
```

| Module | Role | Depends on |
|---|---|---|
| `common` | Event contracts shared by producer and consumer: `EventEnvelope`, `DocIngestedV1`, `DocFailedV1`, `Topics`, `EventCodec` | Jackson only (no Spring) |
| `api-service` | REST API, upload use case, Mongo + Kafka + storage adapters, Spring AI `ChatClient` | common |
| `ingest-worker` | Kafka consumer, validation step, retry/DLQ, Mongo adapters | common |

Start reading in this order: `common/…/event/EventEnvelope.java` → `api-service/…/application/DocumentService.java` → `ingest-worker/…/application/IngestedDocumentProcessor.java` → `ingest-worker/…/config/WorkerConfig.java`.

## 2. Package layout (hexagonal / ports and adapters, ADR 0004)

Both services use the same layout under `com.auditflow.api` / `com.auditflow.worker`:

```
domain/            plain Java model (records, enums)            – no framework imports
application/       use cases (services) + exceptions             – no framework imports
  port/in/         what the outside world can ask (interfaces)
  port/out/        what the core needs from the outside (interfaces)
adapter/in/web     REST controllers, error mapping, filters      – Spring MVC
adapter/in/kafka   Kafka listeners, DLQ recoverer                – Spring Kafka
adapter/out/mongo  MongoTemplate implementations of ports       – Spring Data MongoDB
adapter/out/kafka  KafkaTemplate implementation of ports         – Spring Kafka
adapter/out/llm    Spring AI implementation of LlmPort           – Spring AI
adapter/out/storage local-disk file storage
config/            @Configuration that wires services + @ConfigurationProperties
```

The application services are **not** Spring beans by annotation: `config/ApplicationConfig.java` (api) and `config/WorkerConfig.java` (worker) create them with `new`. That keeps the core framework-free and unit-testable with plain Mockito.

`ArchitectureTest` (ArchUnit) in each module fails the build if `domain`/`application` import Spring, Kafka, Mongo or any adapter, and (api-service) if anything outside `adapter.out.llm` touches `org.springframework.ai`.

## 3. Upload flow, step by step (api-service)

| # | Where | What happens |
|---|---|---|
| 1 | `adapter/in/web/CorrelationIdFilter` | Reads `X-Correlation-Id` (or creates a UUID), puts it in the SLF4J MDC so every log line carries it, echoes it on the response. |
| 2 | `adapter/in/web/DocumentController#upload` | `POST /api/v1/documents` (multipart `file`). Reads `Idempotency-Key` and `X-Tenant-Id` (default `t-001` until auth in a later phase). Builds an `UploadDocumentCommand` record. |
| 3 | `application/DocumentService#upload` → `validate` | Rejects empty files and content types not in `auditflow.upload.allowed-content-types` (`InvalidUploadException` → 400/415). |
| 4 | `DocumentService#findExisting` | If the client sent an `Idempotency-Key` already used by this tenant → return the existing document (`duplicate: true`). |
| 5 | `Checksums.sha256` + `repository.findBySha256` | Same file content already uploaded by this tenant → return the existing document. |
| 6 | `port/out/FileStorage` → `adapter/out/storage/LocalFileStorage` | Writes bytes to `<root>/<tenant>/<documentId>`; guards against path traversal. |
| 7 | `port/out/DocumentRepository` → `adapter/out/mongo/MongoDocumentRepository#insert` | Inserts into `documents`. Two **unique indexes** (`tenantId+sha256`, `tenantId+idempotencyKey` partial) make dedupe safe under concurrency: if two requests race, one gets `DuplicateKeyException` → mapped to `DuplicateDocumentException` → service deletes its file and returns the winner. |
| 8 | `port/out/DocumentEventPublisher` → `adapter/out/kafka/KafkaDocumentEventPublisher` | Wraps a `DocIngestedV1` in an `EventEnvelope` (eventId, type, version, time, tenant, correlationId), sends it to `doc.ingested` keyed by documentId, adds a `correlationId` header, and **waits for the broker ack** (5 s timeout). |
| 9 | `DocumentService` (compensation) | If Kafka does not ack: delete the Mongo row and the file, throw `EventPublishException` → 503. The client can simply retry. |
| 10 | `DocumentController` | Returns `202 Accepted` + `Location: /api/v1/documents/{id}` + `{documentId, status, duplicate}`. |

`GET /api/v1/documents/{id}` → `DocumentService#get` → returns 404 if the document belongs to another tenant (no information leak). `DocumentResponse` hides internal fields like `storagePath`.

Errors: `adapter/in/web/ApiExceptionHandler` maps every exception to RFC 9457 `application/problem+json` with a stable `type` URI and the `correlationId`.

## 4. Worker flow, step by step (ingest-worker)

| # | Where | What happens |
|---|---|---|
| 1 | `adapter/in/kafka/DocIngestedListener` | `@KafkaListener` on `doc.ingested` (group `ingest-worker`, concurrency 3). Decodes JSON with `EventCodec`; malformed JSON → `InvalidEventException`. Puts correlationId + documentId in MDC. |
| 2 | `application/IngestedDocumentProcessor#process` | Checks `processing_steps` for `documentId:VALIDATE`. Already `DONE` → skip (**idempotent consumer**: Kafka is at-least-once). |
| 3 | `ProcessingStepStore#startAttempt` → `MongoProcessingStepStore` | Atomic `findAndModify` upsert: status `IN_PROGRESS`, `attempts += 1`. |
| 4 | `RawFileReader` → `LocalRawFileReader` | Reads the file; missing → `RawFileMissingException` (retryable). |
| 5 | `IngestedDocumentProcessor` | Re-computes SHA-256; mismatch → `ChecksumMismatchException` (not retryable). |
| 6 | `markDone` + `DocumentStatusUpdater#markValidated` | `processing_steps` → `DONE`, `documents.status` → `VALIDATED`. |

### Retry and DLQ (`config/WorkerConfig#kafkaErrorHandler`)
- `DefaultErrorHandler` with `ExponentialBackOffWithMaxRetries(3)`, initial 1 s, ×4 → waits 1 s, 4 s, 16 s (values from `auditflow.worker.retry.*`, shortened in the `test` profile).
- `addNotRetryableExceptions(InvalidEventException, ChecksumMismatchException)`: retrying cannot fix them, so they go to the DLQ at once.
- After the last attempt, `adapter/in/kafka/DocFailedRecoverer` (a `ConsumerRecordRecoverer`):
  marks the step and the document `FAILED`, then publishes a **typed** `DocFailedV1` event (documentId, step, attempts, errorType, message, source topic/partition/offset, tenant, correlationId) to `doc.failed`. If that publish fails it throws, so the record is re-delivered rather than lost.
- Listener uses `ack-mode: record` and `enable-auto-commit: false`: the offset is committed only after success or after the recoverer has run.

## 5. AI part: ChatClient and the provider switch (ADR 0001)

- `adapter/out/llm/SpringAiLlmAdapter` gets the auto-configured `ChatClient.Builder`, builds a `ChatClient`, and calls `prompt().system(..).user(..).call().chatResponse()`. It returns answer, provider, model name (from `ChatResponseMetadata`) and latency. Failures become `LlmUnavailableException` → 503.
- `application/AssistantService` owns the system prompt (English/Italian answers). Endpoint: `GET /api/v1/assistant/hello?message=…`.
- **Which model?** Only YAML decides:
  - `application.yml`: `spring.ai.model.chat=ollama`, `embedding=ollama`; `image/moderation/audio = none` so unused OpenAI beans (and their API-key checks) are not created.
  - `application-local.yml` (default profile): `spring.ai.ollama.base-url`, `chat.model=qwen3:8b`, `embedding.model=nomic-embed-text`.
  - `application-provider.yml`: `spring.ai.model.chat=openai`, `spring.ai.openai.api-key=${OPENAI_API_KEY}`.
  - `spring.ai.retry.max-attempts=2`: a stopped Ollama fails in seconds instead of minutes.
- Spring AI features used in P1: `ChatClient` fluent API, model auto-configuration with `spring.ai.model.*` selectors, provider starters (Ollama, OpenAI), `ChatResponseMetadata`, Spring AI retry config. Advisors, structured output, RAG, tools and MCP come in P2–P5.

## 6. Configuration

| Property | Where | Purpose |
|---|---|---|
| `spring.mongodb.uri`, `spring.kafka.bootstrap-servers` | both `application.yml` | Infra endpoints (env: `MONGO_URI`, `KAFKA_BOOTSTRAP_SERVERS`) |
| `spring.kafka.producer.acks=all`, `enable.idempotence=true` | both | No lost or duplicated produce on retry |
| `auditflow.storage.root` → `StorageProperties` | api | Upload folder (default `~/.auditflow/uploads`) |
| `auditflow.upload.*` → `UploadProperties` | api | Allowed MIME types, default tenant |
| `auditflow.worker.retry.*` → `RetryProperties` | worker | Back-off policy |
| `logging.structured.format.console=ecs` | both | JSON logs (set `LOG_FORMAT=` for plain text) |
| `spring.threads.virtual.enabled=true` | both | Java 21 virtual threads for request/listener threads |

All custom settings are validated `@ConfigurationProperties` records; the app refuses to start with invalid values.

## 7. Tests (53, all green; coverage 94–100 %)

| Test | Type | Covers |
|---|---|---|
| `common/EventCodecTest` | unit | JSON round trip, malformed/empty events |
| `api/application/DocumentServiceTest` | unit (Mockito) | new upload, key dedupe, content dedupe, concurrent race, compensation, validation, tenant isolation |
| `api/adapter/in/web/DocumentControllerTest` | `@WebMvcTest` | 202/Location, headers, ProblemDetail mapping, assistant endpoint |
| `api/adapter/out/llm/SpringAiLlmAdapterTest` | unit with mocked `ChatModel` | answer/model mapping, error wrapping |
| `api/adapter/out/storage/LocalFileStorageTest` | unit | write/delete, path traversal |
| `api/DocumentUploadIntegrationTest` | Testcontainers Kafka + Mongo | full upload → Mongo → `doc.ingested`, dedupe, tenant 404 |
| `api/ProviderSwitchIntegrationTest` | Testcontainers | `local` profile → `OllamaChatModel`, `provider` → `OpenAiChatModel` |
| `worker/IngestPipelineIntegrationTest` | Testcontainers | happy path + duplicate event, checksum → DLQ (1 attempt), missing file → 3 attempts → DLQ, poison message → DLQ |
| `*/ArchitectureTest` | ArchUnit | hexagonal rules |

Quality gates on every build: Spotless, Checkstyle, JaCoCo ≥ 80 %, SpotBugs. CI also builds Docker images and runs CodeQL.

## 8. Interview Q&A

**Q: Walk me through what happens when a user uploads an invoice.**
The API validates type and size, de-duplicates by idempotency key and SHA-256, stores the file, inserts a `RECEIVED` document in MongoDB and publishes a versioned `doc.ingested` event keyed by document id, waiting for the broker ack. It answers `202 Accepted` immediately; the worker validates asynchronously and moves the status to `VALIDATED`, or to `FAILED` with a `doc.failed` event.

**Q: How do you guarantee idempotency?**
Three layers: (1) the client's `Idempotency-Key`, (2) content hash per tenant, both backed by unique MongoDB indexes so concurrent requests cannot both win, (3) on the consumer side a `processing_steps` document keyed `documentId:STEP`; if the step is `DONE`, redelivered events are skipped. The producer also uses `enable.idempotence=true` and `acks=all`.

**Q: Database write and Kafka publish are two systems. What about consistency?**
P1 uses synchronous publish with compensation: if Kafka does not ack, the Mongo row and file are removed and the client gets 503 and can retry safely thanks to idempotency. The known gap (crash between insert and publish) is closed later with a transactional outbox (or Debezium CDC on the outbox collection).

**Q: How do retries and the DLQ work?**
Spring Kafka `DefaultErrorHandler` with exponential back-off 1 s/4 s/16 s. Errors that retrying cannot fix (bad JSON, checksum mismatch) are classified non-retryable and skip straight to recovery. A custom `ConsumerRecordRecoverer` publishes a typed `doc.failed` event with the source offset and attempt count, so ops/UI can act on it, instead of a raw byte copy.

**Q: How do you switch from Ollama to OpenAI?**
Only configuration: both starters are on the classpath, `spring.ai.model.chat` selects one, and the `provider` profile flips it to `openai`. The code depends on `ChatClient` behind an `LlmPort`, and a test asserts each profile yields the right `ChatModel` bean. Local-first keeps invoice data on the machine by default.

**Q: Why hexagonal architecture, and how do you enforce it?**
Business rules (dedupe, compensation, validation) are plain Java tested with Mockito in milliseconds; Mongo, Kafka, disk and the LLM are swappable adapters. ArchUnit tests fail the build if the core imports Spring, Kafka, Mongo or an adapter.

## 9. Known limits (next phases)
- Transactional outbox instead of compensation.
- Authentication (Keycloak/JWT) replaces the `X-Tenant-Id` header.
- Extraction (FatturaPA XML parser, PDF/vision structured output) plugs in after `VALIDATE` in P2.
- Files on local disk; object storage later.
