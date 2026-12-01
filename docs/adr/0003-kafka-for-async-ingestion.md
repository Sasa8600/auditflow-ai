# 0003. Kafka for asynchronous document ingestion

- **Status:** Accepted
- **Date:** 2026-12-01

## Context
Extraction and embedding with a local LLM take seconds to minutes per document. Uploads must return fast, failures must be retryable and visible, and steps should scale independently.

## Decision
- Upload returns `202 Accepted`; pipeline runs over Kafka topics `doc.ingested` → `doc.extracted` → `doc.chunked`, failures to `doc.failed` (DLQ). AI audit events on `ai.audit.events`.
- Key = `documentId` (ordering per document). Events are versioned JSON (`v1`) with a common envelope.
- Consumers are idempotent (dedupe on `documentId + step` in Mongo); retry with exponential backoff (3x) via Spring Kafka `DefaultErrorHandler` → `DeadLetterPublishingRecoverer`.
- Single-node KRaft locally.

## Alternatives considered
- **Synchronous processing:** simple, but blocks requests and loses work on crash.
- **Spring `@Async` / DB queue:** no replay, weaker story.
- **RabbitMQ:** fine for work queues; Kafka gives replay, audit stream and matches job-market demand.

## Consequences
- ➕ Resilient, observable, replayable pipeline; strong event-driven showcase.
- ➖ Eventual consistency in UI (status polling/SSE); extra RAM (~512 MB).
- Follow-up: transactional outbox if we ever need DB + event atomicity.
