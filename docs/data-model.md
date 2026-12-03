# Data model

## MongoDB (`auditflow` database)

```mermaid
erDiagram
    DOCUMENT ||--o| INVOICE : "extracted into"
    DOCUMENT ||--o{ COMPLIANCE_FINDING : "has"
    CONVERSATION ||--o{ CHAT_MESSAGE : "contains"
    DOCUMENT ||--o{ PROCESSING_STEP : "tracked by"
    AI_AUDIT_EVENT }o--|| CONVERSATION : "belongs to"

    DOCUMENT {
        string _id "UUID"
        string tenantId
        string fileName
        string contentType "MIME: application/xml, application/pdf, image/jpeg|png"
        long sizeBytes
        string sha256 "dedupe"
        string storagePath
        string status "RECEIVED|VALIDATED|EXTRACTED|INDEXED|FAILED"
        string idempotencyKey
        date createdAt
        date updatedAt
    }
    INVOICE {
        string _id "= documentId (one invoice per document)"
        string documentId
        string tenantId
        string invoiceNumber
        date issueDate
        object supplier "name, vatNumber(P.IVA), taxCode(CF), country"
        object customer
        string documentType "FatturaPA TipoDocumento, e.g. TD01"
        array lines "lineNumber, description, quantity, unitPrice, vatRate, netAmount"
        decimal totalNet
        decimal totalVat
        decimal totalGross
        string currency
        string source "FATTURAPA_XML|LLM_PDF|LLM_VISION"
        double extractionConfidence
        date createdAt
        date updatedAt
    }
    COMPLIANCE_FINDING {
        string _id "documentId:index"
        string tenantId
        string documentId
        string invoiceId
        string ruleId "e.g. VAT_TOTAL_MISMATCH"
        string field "e.g. totalVat"
        string severity "INFO|WARN|HIGH"
        string explanation
        array citations
    }
    PROCESSING_STEP {
        string _id "documentId:step"
        string step "VALIDATE|EXTRACT|INDEX"
        string status "IN_PROGRESS|DONE|FAILED"
        int attempts
        string lastError
        date updatedAt
    }
    CONVERSATION {
        string _id "UUID, collection conversations"
        string tenantId
        string title "first message, 80 chars"
        date createdAt
        date updatedAt
    }
    CHAT_MESSAGE {
        string _id "conversation id, collection chat_memory"
        array messages "ordered [{type USER|ASSISTANT|SYSTEM, content}]"
        date updatedAt
    }
    AI_AUDIT_EVENT {
        string _id "event id, collection ai_audit_events"
        string tenantId
        string correlationId
        string operation "ask|chat|router|assistant|chat-client"
        string conversationId
        string agent
        string model
        string provider "ollama|openai"
        string promptSha256
        int promptTokens
        int completionTokens
        long latencyMs
        string outcome "OK|BLOCKED|ERROR"
        int piiRedactions
        boolean cacheHit
        array citedChunkIds
        date occurredAt "TTL 30 d"
    }
    EVAL_RUN {
        string _id "run id, collection eval_runs"
        string tenantId
        date startedAt
        date finishedAt
        string provider
        string model
        boolean judged
        object scores "routingAccuracy, factRecall, citationRate, relevancyRate, groundednessRate, p50/p95LatencyMs"
        array results "per case: caseId, routedAgent, factRecall, cited, relevant, grounded, latencyMs, answer, error"
    }
```

Amounts are stored as `Decimal128`. Indexes: `documents {tenantId, sha256}` unique · `documents {tenantId, idempotencyKey}` unique (partial, only when present) · `invoices {tenantId, issueDate}` · `invoices {tenantId, supplier.vatNumber}` · `compliance_findings {documentId}` · `ai_audit_events {occurredAt}` TTL 30 d + `{tenantId, occurredAt}` · `processing_steps._id` = idempotency key.

No Mongo migration tool: collections and indexes are created at startup by the adapters that own them (`ensureIndexes`/`createIndexes`). Invoices are validated in Java (`InvoiceValidator`: totals, Italian VAT rates, partita IVA / codice fiscale check digits) before they are stored, not by a MongoDB JSON Schema.

## PostgreSQL + pgvector

```sql
-- common/src/main/resources/db/migration/V1__document_chunk.sql (Flyway, ADR 0009)
CREATE TABLE document_chunk (
    id          UUID PRIMARY KEY,                       -- name-based UUID of documentId:chunkIndex
    content     TEXT        NOT NULL,
    metadata    JSONB       NOT NULL DEFAULT '{}',      -- tenantId, documentId, chunkIndex, fileName, invoiceNumber, supplierName, issueDate, ...
    embedding   VECTOR(768) NOT NULL,                   -- nomic-embed-text = 768 dims (OpenAI asked for 768 too)
    tenant_id   TEXT GENERATED ALWAYS AS (metadata ->> 'tenantId') STORED,
    document_id TEXT GENERATED ALWAYS AS (metadata ->> 'documentId') STORED,
    chunk_index INT  GENERATED ALWAYS AS ((metadata ->> 'chunkIndex')::int) STORED,
    content_tsv TSVECTOR GENERATED ALWAYS AS (to_tsvector('simple', content)) STORED,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ON document_chunk USING hnsw (embedding vector_cosine_ops);
CREATE INDEX ON document_chunk USING gin (content_tsv);
CREATE INDEX ON document_chunk (tenant_id, document_id);
```
Spring AI's `PgVectorStore` writes only `id, content, metadata, embedding`; Postgres fills the generated columns.
Hybrid search = top-k×4 vector + top-k×4 full-text → **Reciprocal Rank Fusion** (k = 60) → top-k. Migrations: **Flyway** (both services run them; the history table lock makes that safe). Changing embedding model ⇒ new column/table + re-index job.

## Redis
Redis Stack (RediSearch), used by the semantic answer cache (ADR 0012).

| Key | Value | TTL |
|---|---|---|
| `auditflow:answer-cache:{id}` (index `auditflow-answer-cache`) | question text, embedding, `scope` TAG = `sha256(tenant\|dataVersion)` | 24 h |
| `auditflow:answer:{id}` | `GroundedAnswer` JSON (answer, citations, model) | 24 h |
| `auditflow:data-version:{tenant}` | counter, `INCR` on every `doc.chunked` | – |
