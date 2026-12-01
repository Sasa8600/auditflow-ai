# REST API (v1)

Base path `/api/v1`. Auth: Bearer JWT (Keycloak). Errors: `application/problem+json` (RFC 9457). OpenAPI at `/v3/api-docs`, UI at `/swagger-ui.html`.

| Method | Path | Description | Role |
|---|---|---|---|
| `POST` | `/documents` | Upload file (multipart). Header `Idempotency-Key`. → `202 {documentId}` | USER |
| `GET` | `/documents/{id}` | Status + metadata | USER |
| `GET` | `/documents/{id}/events` | SSE stream of processing status | USER |
| `GET` | `/documents?status=&type=&page=` | List | USER |
| `GET` | `/invoices?from=&to=&supplier=&category=` | Extracted invoices | USER |
| `GET` | `/invoices/{id}/findings` | Compliance findings with citations | USER |
| `POST` | `/search` | `{query, topK?}` → hybrid hits `[{chunkId, documentId, chunkIndex, fileName, content, score, vectorRank, keywordRank, metadata}]` (P3) | USER |
| `POST` | `/ask` | `{question}` → `{answer, citations[{index, documentId, chunkIndex, fileName, snippet, score, cited}], provider, model, latencyMs}` (P3, one-shot RAG) | USER |
| `POST` | `/chat` | `{conversationId?, message, lang?}` → SSE tokens + final `{answer, citations, agent, cacheHit}` | USER |
| `GET` | `/conversations/{id}` | History | USER |
| `DELETE` | `/conversations/{id}` | Delete (GDPR) | USER |
| `GET` | `/audit?conversationId=&from=` | AI audit trail | AUDITOR |
| `POST` | `/evals/run` | Run golden-set evaluation | ADMIN |
| `GET` | `/evals/latest` | Latest eval scores | AUDITOR |
| `POST` | `/gdpr/export` · `/gdpr/delete` | Tenant/user data export or erase | ADMIN |

## MCP server tools (`/mcp`)
| Tool | Description |
|---|---|
| `find_invoices` | Filter invoices by date/supplier/category |
| `monthly_spend_summary` | Aggregated spend per month/category |
| `search_documents` | Hybrid search with citations |
| `check_vat` | Validate VAT rate/number for an invoice |

## SSE event format (`/chat`)
```
event: token     data: {"t":"La spesa"}
event: tool      data: {"name":"monthly_spend_summary","status":"done"}
event: final     data: {"answer":"…","citations":[{"documentId":"…","chunk":3}],"agent":"SpendAnalyst","cacheHit":false}
```
