# P5 code walkthrough: guardrails, audit, semantic cache, MCP and TOON

Phase 5 makes the copilot **safe to run against a hosted model**, **auditable**, **faster on repeated questions**, and **usable from any MCP client**. Everything is in `api-service`; `common` gains the `AiAuditV1` event.

## 1. The big picture

```
                   every ChatClient.Builder (ChatClientCustomizer beans)
                   ┌────────────────────────────────────────────────────────────────────┐
request ─▶ AuditAdvisor ─▶ SafeGuardAdvisor ─▶ memory / RAG / tools ─▶ PiiRedactionAdvisor ─▶ ChatModel
            (time, emit)    (refuse injection)                          (mask PII, provider only)
                   └──────────── AuditRecord ──▶ KafkaAuditTrail ──▶ ai.audit.events ──▶ AuditEventListener
                                                                                        ──▶ Mongo ai_audit_events (TTL 30 d)
                                                                                        ──▶ GET /api/v1/audit

POST /api/v1/ask ─▶ QuestionAnsweringService
                     ├─ AnswerCache.lookup(tenant, q) ── hit ─▶ answer (cacheHit=true) + audit
                     └─ miss ─▶ RAG (P3) ─▶ store if it has citations
doc.chunked ─▶ DocChunkedListener ─▶ documentsChanged(tenant) ─▶ data version +1 (old entries never match)

MCP client ─▶ /mcp (Streamable HTTP) ─▶ InvoiceMcpTools / AuditPrompts ─▶ same use cases as REST

agent @Tool result ─▶ ToonResultConverter ─▶ TOON table (≈ 40% fewer tokens than JSON)
```

## 2. Classes by layer

| Layer | Class | Role |
|---|---|---|
| domain | `guardrail/PiiRedactor`, `PiiType`, `Redaction` | Regex masking with per-type counts; Luhn check for cards; keeps the partita IVA |
| domain | `audit/AuditRecord` | One audited call: metadata + outcome `OK`/`BLOCKED`/`ERROR` |
| application | `QuestionAnsweringService` | Cache lookup → RAG → store; audits hits; `documentsChanged` |
| application | `AuditService` | Store / list audit records (limit 1..200) |
| port out | `AuditTrail`, `AuditLog`, `AnswerCache` | Emit audit events, query them, semantic cache |
| port in | `AuditUseCase`, `InvalidateAnswersUseCase` | For the Kafka listeners and the controller |
| adapter.out.llm.guardrail | `GuardrailCustomizer`, `PiiRedactionAdvisor`, `GuardrailProperties` | SafeGuard + redaction on every client |
| adapter.out.llm.audit | `AuditCustomizer`, `AuditAdvisor` | Call + stream auditing, tokens from `Usage`, chunk ids from RAG context |
| adapter.out.llm.tools | `ToonResultConverter` | `ToolCallResultConverter` that writes TOON |
| adapter.out.kafka | `KafkaAuditTrail` | Async publish, key = tenant |
| adapter.out.mongo | `MongoAuditLog` | Idempotent upsert, TTL + tenant/time indexes |
| adapter.out.vector.cache | `RedisSemanticAnswerCache`, `AnswerCacheConfig`, `NoopAnswerCache` | `RedisVectorStore` built by hand; fail-open |
| adapter.in.kafka | `AuditEventListener`, `DocChunkedListener` | Audit sink; cache invalidation |
| adapter.in.mcp | `InvoiceMcpTools`, `AuditPrompts`, `McpProperties` | MCP tools and prompts |
| adapter.in.web | `AuditController` | `GET /api/v1/audit?limit=` |

## 3. Flow details

**Advisor order.** Advisors are sorted by `getOrder()` (lower runs first on the request, last on the response):

| Order | Advisor | Why there |
|---|---|---|
| `HIGHEST + 50` | `AuditAdvisor` | Outermost: sees blocked requests and errors, measures everything |
| `HIGHEST + 100` | `SafeGuardAdvisor` | Before memory, so a refused message is not stored |
| `HIGHEST + 1000` | `MessageChatMemoryAdvisor` | Spring AI default |
| `0` | `RetrievalAugmentationAdvisor` | Adds the numbered sources |
| `LOWEST - 1000` | `PiiRedactionAdvisor` | Last before the model: masks question, sources and history together |

**Audit for streams.** `ChatClientMessageAggregator.aggregateChatClientResponse(flux, consumer)` lets tokens flow to the user and calls the consumer once with the merged response, which is when the record is emitted. The correlation id is read from MDC when the advisor is entered.

**Blocked = refusal text.** `SafeGuardAdvisor` returns a normal response with the configured text, so `AuditAdvisor` marks the outcome `BLOCKED` when the answer equals that text.

**Semantic cache.** The scope tag is `sha256(tenant|version)[0..32]`, so it is hex only and safe in a RediSearch TAG query. `store` writes `auditflow:answer:{id}` with `PX ttl`, adds the vector document and sets the same TTL on its key. `lookup` does a top-1 search with `similarityThreshold(0.95)` and `filterExpression("scope == '…'")`, then reads the answer key. An expired answer key means a miss.

**MCP.** The starter scans beans for `@McpTool` / `@McpPrompt` and registers them with a sync MCP server on `/mcp`. Each tool is a thin adapter: parse ISO dates, apply defaults, call `QueryInvoicesUseCase` / `SearchDocumentsUseCase` for `auditflow.mcp.tenant`, and return records (JSON for the client).

**TOON.** `@Tool(resultConverter = ToonResultConverter.class)`: the object is serialised with Jackson 3 (dates as ISO strings) and then `JToon.encodeJson`. A list of uniform records becomes `[n]{field,…}:` plus one row per item. Numbers are canonical (`100.00` → `100`).

## 4. Spring AI features used in P5

| Feature | Where |
|---|---|
| `ChatClientCustomizer` (applied to every auto-configured `ChatClient.Builder`) | `GuardrailCustomizer`, `AuditCustomizer` |
| Built-in `SafeGuardAdvisor` | `GuardrailCustomizer` |
| Custom `BaseAdvisor` (before/after) | `PiiRedactionAdvisor` |
| Custom `CallAdvisor` + `StreamAdvisor`, `ChatClientMessageAggregator` | `AuditAdvisor` |
| Advisor ordering (`Ordered`) and advisor context params | all advisors, `AuditAdvisor.OPERATION/AGENT` |
| `ChatResponseMetadata.getUsage()` (prompt/completion tokens), `RetrievalAugmentationAdvisor.DOCUMENT_CONTEXT` | `AuditAdvisor` |
| `RedisVectorStore` with TAG metadata field, `SearchRequest` threshold + filter expression | `AnswerCacheConfig`, `RedisSemanticAnswerCache` |
| MCP server starter (WebMVC, Streamable HTTP), `@McpTool` + `@McpAnnotations`, `@McpToolParam`, `@McpPrompt` + `@McpArg` | `adapter/in/mcp` |
| `ToolCallResultConverter` per `@Tool` | `ToonResultConverter` |

Patterns: **chain of responsibility** (advisors), **decorator** (customizers wrap every client), **cache-aside** (answer cache), **outbox-like async audit** (Kafka, not in the request path), **ports and adapters** (MCP as one more inbound adapter).

## 5. Configuration

| Property | Default | Purpose |
|---|---|---|
| `auditflow.guardrails.pii-mode` | `PROVIDER_ONLY` | `OFF` / `PROVIDER_ONLY` / `ALWAYS` (`AUDITFLOW_PII_MODE`) |
| `auditflow.guardrails.blocked-phrases` | 8 EN/IT phrases | Refused by `SafeGuardAdvisor` (case-insensitive substring) |
| `auditflow.guardrails.blocked-response` | polite refusal | Returned instead of a model call |
| `auditflow.audit.retention` | `30d` | Mongo TTL on `ai_audit_events` |
| `auditflow.cache.enabled` | `true` | `AUDITFLOW_CACHE_ENABLED=false` → no-op cache |
| `auditflow.cache.redis-uri` | `redis://localhost:6379` | Redis Stack (`REDIS_URI`) |
| `auditflow.cache.similarity-threshold` / `ttl` | `0.95` / `24h` | Hit threshold, entry lifetime |
| `auditflow.mcp.tenant` | `t-001` | Tenant served over MCP |
| `spring.ai.mcp.server.*` | name `auditflow-mcp`, `SYNC`, `STREAMABLE` | MCP server identity and transport |

Connect an MCP client (e.g. Claude Desktop through `mcp-remote`, or MCP Inspector) to `http://localhost:8080/mcp`.

## 6. Tests

| Test | Type | Covers |
|---|---|---|
| `PiiRedactorTest` | unit | Each PII type, P.IVA/amounts/dates kept, Luhn negatives, compact IBAN |
| `GuardrailAdvisorsTest` | unit, mocked `ChatModel` | Redaction of system + user text per mode, SafeGuard refuses without calling the model |
| `AuditAdvisorTest` | unit | Tokens, model, context params, `BLOCKED`, `ERROR` rethrown, stream audited once, audit failure tolerated |
| `AuditServiceTest`, `AuditEventListenerTest` | unit | Limits; decode → store; malformed events skipped |
| `QuestionAnsweringServiceTest` | unit | Hit skips the model and is audited; only grounded answers cached; invalidation |
| `RedisSemanticAnswerCacheTest`, `DocChunkedListenerTest` | unit, mocked Redis | Scope per tenant/version, TTLs, JSON round trip, fail-open |
| `InvoiceMcpToolsTest` | unit | Tenant from config, defaults, date errors, prompts |
| `ToonResultConverterTest` | unit + benchmark | Tabular TOON, decode round trip, **20 invoices: 1,922 JSON tokens vs 1,133 TOON (−41%, o200k_base)** |
| `AnswerCacheIntegrationTest` | Testcontainers Redis Stack | Hit, other tenant miss, different question miss, invalidation |
| `McpServerIntegrationTest` | real MCP client over HTTP | Handshake, tool list, `check_vat_number` call, prompt |
| `ChatIntegrationTest` | Testcontainers | Injection refused over SSE, `BLOCKED` record visible at `/api/v1/audit` via Kafka → Mongo |

## 7. Interview Q&A

**Q: How do you make sure no `ChatClient` skips the guardrails?**
Through `ChatClientCustomizer` beans. Spring AI's auto-configured `ChatClient.Builder` is a prototype that applies every customizer, so each adapter that injects a builder already has the audit, safeguard and redaction advisors. Their `getOrder()` decides where they sit relative to memory and RAG.

**Q: Why is PII redaction the last advisor and not the first?**
Personal data also arrives through the RAG context and the conversation history, which are added by earlier advisors. Running last masks the final prompt exactly as the model will see it. In `PROVIDER_ONLY` mode the local Ollama model still sees raw text, because nothing leaves the machine.

**Q: What does the audit trail store, and why Kafka?**
Metadata only: tenant, operation, agent, provider, model, token usage, latency, the number of masked values, cited chunk ids, outcome, and a SHA-256 of the prompt instead of its text. Publishing is asynchronous, so the user's answer never waits for the audit write. Other consumers, such as a SIEM, can subscribe, and the Mongo sink is idempotent with a 30-day TTL.

**Q: Spring AI has a `SemanticCacheAdvisor`. Why didn't you use it for `/ask`?**
A cached `ChatResponse` loses the RAG document context, so hits would come back without citations. Placed after RAG, the key would be the augmented prompt, which is mostly retrieved chunks. I cache the whole `GroundedAnswer` behind a port instead, still on Spring AI's `RedisVectorStore`, scoped by tenant and data version (ADR 0012).

**Q: How do you invalidate a semantic cache?**
I don't delete anything. Every entry is tagged with `hash(tenant, dataVersion)`, and a new indexed document bumps the version through the `doc.chunked` event. Old entries never match again and expire by TTL. That is O(1), with no scan and no race with readers.

**Q: What is MCP, and how does your server fit the architecture?**
The Model Context Protocol is a standard way for AI clients to discover and call tools, prompts and resources. The Spring AI starter serves it over Streamable HTTP and registers `@McpTool`/`@McpPrompt` methods. In hexagonal terms it is just another inbound adapter, next to REST and Kafka, calling the same use cases. It has read-only hints and is pinned to one tenant until OAuth2.

**Q: What is TOON and when would you not use it?**
Token-Oriented Object Notation writes a list of uniform objects as one header with the field names and one CSV-like row each. Keys are not repeated, which saved 41% of tokens on 20 invoices. I use it only for data the model reads (tool results). Structured output and tool arguments stay JSON, because models are trained to produce JSON reliably, and MCP clients get JSON.

## 8. Known limits (next phases)
- Tenant is configuration-based for REST and MCP; OAuth2/Keycloak with tenant claims comes with deployment (P8).
- Tool results inside the tool loop are not redacted; regex does not catch personal names.
- Cache threshold and TOON accuracy are not yet measured on a golden set (P6 evals); no metrics for hit ratio or tokens yet (P6 observability).
