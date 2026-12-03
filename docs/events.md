# Kafka events

| Topic | Producer | Consumer | Key | Partitions (local) | Retention |
|---|---|---|---|---|---|
| `doc.ingested` | api-service | ingest-worker (group `ingest-worker`: validate + extract) | documentId | 3 | broker default (7 d) |
| `doc.extracted` | ingest-worker | ingest-worker indexer (group `ingest-worker-indexer`: chunk + embed) | documentId | 3 | broker default (7 d) |
| `doc.chunked` | ingest-worker | api-service (group `api-service-cache`: bumps the tenant data version, so cached `/ask` answers go stale) | documentId | 3 | broker default (7 d) |
| `doc.failed` | ingest-worker (DLQ) | none yet (inspect with kafka-ui; the document status is set to `FAILED`) | documentId | 1 | broker default (7 d) |
| `ai.audit.events` | api-service | api-service (group `api-service-audit`) → Mongo `ai_audit_events` | tenantId | 3 | 30 d (`retention.ms` set on create) |

Topics are created on startup by the producing service (`KafkaTopicConfig`, `WorkerConfig`) with replication factor 1 (local).

## Envelope (all events)
```json
{
  "eventId": "uuid",
  "eventType": "doc.ingested",
  "version": 1,
  "occurredAt": "2026-12-01T08:00:00Z",
  "tenantId": "t-001",
  "correlationId": "uuid",
  "payload": { }
}
```

## Payloads (v1)
```json
// doc.ingested
{ "documentId": "…", "contentType": "application/pdf", "sha256": "…", "storagePath": "…" }

// doc.extracted
{ "documentId": "…", "invoiceId": "…", "source": "LLM_PDF", "confidence": 0.91, "findings": 2, "highFindings": 1 }

// doc.chunked
{ "documentId": "…", "chunks": 14, "embeddingModel": "nomic-embed-text", "dimensions": 768 }

// doc.failed (step: VALIDATE | EXTRACT from doc.ingested, INDEX from doc.extracted)
{ "documentId": "…", "step": "EXTRACT", "attempts": 3, "errorType": "ExtractionUnavailableException", "message": "…",
  "sourceTopic": "doc.ingested", "sourcePartition": 0, "sourceOffset": 42 }

// ai.audit.events (key = tenantId; consumer api-service-audit → Mongo ai_audit_events)
{ "operation": "chat", "conversationId": "…", "agent": "SPEND_ANALYST", "provider": "ollama", "model": "qwen3:8b",
  "promptSha256": "…", "promptTokens": 812, "completionTokens": 145, "latencyMs": 4210,
  "outcome": "OK", "piiRedactions": 0, "cacheHit": false, "citedChunkIds": ["…"] }
```

## Rules
- Java `record` per payload in `common`; JSON via Jackson; schema changes are additive, breaking change ⇒ `version: 2` + new consumer path.
- Consumers idempotent on `(documentId, step)`.
- Error handling: `DefaultErrorHandler` exponential backoff (1 s, 4 s, 16 s) → `DeadLetterPublishingRecoverer` → `doc.failed`.
- Tracing: W3C `traceparent` propagated in Kafka headers (OpenTelemetry).
