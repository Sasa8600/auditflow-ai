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
        string contentType "xml|pdf|image"
        string sha256 "dedupe"
        string storagePath
        string status "RECEIVED|VALIDATED|EXTRACTED|INDEXED|FAILED"
        string docType "INVOICE|CONTRACT|POLICY"
        date createdAt
        string idempotencyKey
    }
    INVOICE {
        string _id "= documentId (one invoice per document)"
        string documentId
        string tenantId
        string invoiceNumber
        date issueDate
        object supplier "name, vatNumber(P.IVA), taxCode(CF), country"
        object customer
        array lines "description, qty, unitPrice, vatRate"
        decimal totalNet
        decimal totalVat
        decimal totalGross
        string currency
        string category
        string source "FATTURAPA_XML|LLM_PDF|LLM_VISION"
        double extractionConfidence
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
        string step "EXTRACT|CHUNK|EMBED"
        string status
        int attempts
        date updatedAt
    }
    CONVERSATION {
        string _id
        string tenantId
        string userId
        date createdAt
    }
    CHAT_MESSAGE {
        string conversationId
        string role
        string content "PII-redacted"
        date timestamp
    }
    AI_AUDIT_EVENT {
        string _id
        string tenantId
        string conversationId
        string agent
        string model
        string provider "ollama|openai"
        string promptSha256
        int promptTokens
        int completionTokens
        long latencyMs
        boolean cacheHit
        array citedChunkIds
        date timestamp
    }
```

Amounts are stored as `Decimal128`. Indexes: `documents {tenantId, sha256}` unique · `documents {tenantId, idempotencyKey}` unique (partial, only when present) · `invoices {tenantId, issueDate}` · `invoices {tenantId, supplier.vatNumber}` · `compliance_findings {documentId}` · `ai_audit_events` TTL none (append-only, capped by retention job) · `processing_steps._id` = idempotency key.

Migrations: **Mongock**. Validation: MongoDB JSON Schema on `invoices`.

## PostgreSQL + pgvector

```sql
CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE document_chunk (
    id            UUID PRIMARY KEY,
    tenant_id     TEXT        NOT NULL,
    document_id   TEXT        NOT NULL,
    chunk_index   INT         NOT NULL,
    content       TEXT        NOT NULL,
    metadata      JSONB       NOT NULL DEFAULT '{}',   -- docType, page, supplier, date
    embedding     VECTOR(768) NOT NULL,                 -- nomic-embed-text = 768 dims
    content_tsv   TSVECTOR GENERATED ALWAYS AS (to_tsvector('simple', content)) STORED,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (document_id, chunk_index)
);
CREATE INDEX ON document_chunk USING hnsw (embedding vector_cosine_ops);
CREATE INDEX ON document_chunk USING gin (content_tsv);
CREATE INDEX ON document_chunk (tenant_id);
```
Hybrid search = top-k vector + top-k full-text → **Reciprocal Rank Fusion** → optional LLM rerank. Migrations: **Flyway**. Changing embedding model ⇒ new column/table + re-index job.

## Redis
| Key | Value | TTL |
|---|---|---|
| `cache:{tenant}:{agent}:{dataVersion}` (vector index) | answer, citations, model | 24 h |
| `dataversion:{tenant}` | counter, bumped on new index | – |
