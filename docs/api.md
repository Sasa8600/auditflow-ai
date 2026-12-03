# REST API (v1)

Base path `/api/v1`. Auth: Bearer JWT (Keycloak) when `auditflow.security.enabled=true` (ADR 0015); the tenant comes from the `tenant_id` claim. With security off (local default) everything is open and `X-Tenant-Id` or the default tenant is used. Errors: `application/problem+json` (RFC 9457). OpenAPI at `/v3/api-docs`, UI at `/swagger-ui.html`.

| Method | Path | Description | Role |
|---|---|---|---|
| `POST` | `/documents` | Upload file (multipart `file`: XML, PDF, JPEG/PNG). Header `Idempotency-Key` (optional). → `202 {documentId, status, duplicate}` + `Location` | USER |
| `GET` | `/documents/{id}` | `{documentId, fileName, contentType, sizeBytes, sha256, status, createdAt, updatedAt}`; status `RECEIVED → VALIDATED → EXTRACTED → INDEXED` or `FAILED` (the UI polls this) | USER |
| `GET` | `/invoices?from=&to=&supplier=&invoiceNumber=&limit=` | Extracted invoices, newest first (P4) | USER |
| `GET` | `/invoices/{id}/findings` | Compliance findings (document id or invoice number) (P4) | USER |
| `GET` | `/invoices/spend/monthly?from=&to=` · `/invoices/spend/suppliers?from=&to=&limit=` | Spend aggregations (P4) | USER |
| `GET` | `/invoices/vat-check/{vatNumber}` | Offline partita IVA check (P4) | USER |
| `POST` | `/search` | `{query, topK?}` → hybrid hits `[{chunkId, documentId, chunkIndex, fileName, content, score, vectorRank, keywordRank, metadata}]` (P3) | USER |
| `POST` | `/ask` | `{question}` → `{answer, citations[{index, documentId, chunkIndex, fileName, snippet, score, cited}], provider, model, latencyMs, cacheHit}` (P3, one-shot RAG; P5 semantic cache) | USER |
| `GET` | `/assistant/hello?message=` | Plain model call: `{answer, provider, model, latencyMs}` (P1 provider check) | USER |
| `POST` | `/chat` | `{conversationId?, message}` → SSE `meta`, `token`, `tool`, `final {conversationId, agent, answer, citations, tools}`, `error` (P4) | USER |
| `GET` | `/conversations/{id}` | History | USER |
| `DELETE` | `/conversations/{id}` | Delete (GDPR) | USER |
| `GET` | `/audit?limit=` | AI audit trail, newest first: `[{id, occurredAt, tenantId, operation, agent, provider, model, promptSha256, promptTokens, completionTokens, latencyMs, outcome, piiRedactions, cacheHit, citedChunkIds}]` (P5) | AUDITOR |
| `POST` | `/evals/run?judge=true` | Run the golden set now (synchronous): `{id, provider, model, judged, scores{routingAccuracy, factRecall, citationRate, relevancyRate, groundednessRate, p50LatencyMs, p95LatencyMs}, results[]}` (P6) | ADMIN |
| `GET` | `/evals/latest` | Latest run, `404` if none (P6) | AUDITOR |

Outside `/api/v1`: `/mcp` (AUDITOR, ADMIN), `/actuator/health/**` and `/actuator/info`, `/v3/api-docs/**` and `/swagger-ui/**` (everyone). Any other path is denied when security is on.

**Planned, not implemented yet:** `GET /documents` (list with filters), `GET /documents/{id}/events` (SSE status stream; the UI polls `GET /documents/{id}` today), `POST /gdpr/export` and `/gdpr/delete` (tenant data export / erase; today `DELETE /conversations/{id}` and the 30-day audit TTL cover part of it).

## MCP server tools (`/mcp`)
Streamable HTTP, server `auditflow-mcp`, tenant from `auditflow.mcp.tenant` (P5). All tools are read-only. With security on, the caller needs the AUDITOR or ADMIN role.

| Tool | Description |
|---|---|
| `find_invoices` | `from?, to?, supplier?, invoiceNumber?, limit?` → invoices, newest first |
| `invoice_findings` | `invoice` (document id or number) → compliance findings |
| `monthly_spend_summary` | `from?, to?` → net/VAT/gross per month |
| `top_suppliers` | `from?, to?, limit?` → suppliers by gross spend |
| `check_vat_number` | `vatNumber` → offline partita IVA check |
| `search_documents` | `query, topK?` → passages from hybrid search |

| Prompt | Arguments |
|---|---|
| `supplier_review` | `supplier` |
| `month_close_check` | `month` (YYYY-MM) |

## SSE event format (`/chat`)
```
event: meta      data: {"conversationId":"…","agent":"SPEND_ANALYST"}
event: tool      data: {"name":"monthly_spend_summary","arguments":"{from=null, to=null}"}
event: token     data: {"t":"La spesa"}
event: final     data: {"conversationId":"…","agent":"SPEND_ANALYST","answer":"…","citations":[{"index":1,"documentId":"…","chunkIndex":3,"cited":true}],"tools":["monthly_spend_summary"]}
event: error     data: {"message":"The ollama chat model failed, please retry"}
```
