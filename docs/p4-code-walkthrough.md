# P4 code walkthrough: agents, tools, memory and streaming

Phase 4 turns AuditFlow into a chat. A message is routed to one of four agents; the agent can call typed tools over the invoice data, remembers the conversation in MongoDB, and streams its answer token by token over Server-Sent Events. Everything is in `api-service`.

## 1. The big picture

```
POST /api/v1/chat {conversationId?, message}            (SSE: text/event-stream)
   │
ChatController ──▶ ChatService
                     │ 1. conversation: create (new) or check tenant owns it (404 otherwise)
                     │ 2. route: LlmIntentClassifier (structured output, temp 0)
                     │          └─ fails / null ─▶ KeywordRouter (EN/IT regex)
                     │ 3. emit meta {conversationId, agent}
                     ▼
              SpringAiAgentRuntime.run(agent, tenant, conversationId, message)
                     │  ChatClient for that agent (built once):
                     │    system prompt prompts/agents/<agent>.st  + {today}
                     │    MessageChatMemoryAdvisor ──▶ OrderedMongoChatMemoryRepository (chat_memory)
                     │    DOCUMENT_QA:  RetrievalAugmentationAdvisor (P3 hybrid RAG)
                     │    others:       @Tool sets
                     │        INVOICE_VALIDATOR   find_invoices, invoice_findings, check_vat, search_documents
                     │        COMPLIANCE_CHECKER  find_invoices, invoice_findings, check_vat, search_documents
                     │        SPEND_ANALYST       monthly_spend_summary, top_suppliers, find_invoices, invoice_findings
                     │  advisor params: conversation id, tenant, ChatTrace
                     │  toolContext:    tenant, ChatTrace (listener)
                     ▼
   token … token   +   tool events (from ChatTrace sink)   ──▶  final {answer, citations, tools}  | error
```

Tools call `QueryInvoicesUseCase`, the same use case behind `GET /api/v1/invoices/...`, which reads MongoDB through `MongoInvoiceReadRepository`.

Reading order: `ChatService` → `SpringAiAgentRuntime` → `tools/*` → `InvoiceQueryService` → `MongoInvoiceReadRepository` → `LlmIntentClassifier` / `KeywordRouter` → `ChatController`.

## 2. New classes

| Layer | Class | Role |
|---|---|---|
| `domain/invoice` | `InvoiceSummary`, `Finding`, `InvoiceFilter`, `SpendBucket`, `VatCheck` | Read model for invoices and aggregations |
| `domain/chat` | `AgentType`, `ChatEvent` (sealed: `Started`, `Token`, `ToolCall`, `Completed`, `Failed`), `ChatMessage` | Chat model |
| `application` | `InvoiceQueryService` | Tenant-scoped, bounded queries; default period last 12 months; offline partita IVA check |
| | `ChatService` | Ownership, routing with fallback, starts the agent turn |
| | `KeywordRouter` | Deterministic EN/IT routing fallback |
| | `InvoiceNotFoundException`, `ConversationNotFoundException` | 404s |
| `application/port` | `QueryInvoicesUseCase`, `ChatUseCase`, `InvoiceReadRepository`, `IntentClassifier`, `AgentRuntime`, `ConversationStore`, `ChatHistory` | |
| `adapter/out/mongo` | `MongoInvoiceReadRepository` | Finds + `$group` aggregations on `Decimal128` |
| | `MongoConversationStore` | `conversations` (id, tenant, title) |
| `adapter/out/llm` | `LlmIntentClassifier` | `entity(RouteDecision.class)` |
| | `SpringAiAgentRuntime` | One `ChatClient` per agent, streaming turn |
| | `ChatTrace` | Per-request tool calls (live) + retrieved chunks |
| | `RagAdvisorFactory`, `Citations` | P3 RAG pieces, now shared by `/ask` and the Q&A agent |
| | `SpringAiChatHistory` | History/delete through `ChatMemoryRepository` |
| `adapter/out/llm/tools` | `InvoiceLookupTools`, `SpendTools`, `ComplianceTools`, `ToolSupport` | `@Tool` methods; tenant from `ToolContext` |
| `adapter/in/web` | `InvoiceController`, `ChatController` | REST + SSE |
| `common` | `ItalianTaxIds` (moved from the worker) | Partita IVA / codice fiscale check digits, shared |

## 3. Flow, step by step

| # | Where | What happens |
|---|---|---|
| 1 | `ChatController#chat` | `@Valid` body (message ≤ 4000 chars), tenant = default tenant until auth (P5). Returns `Flux<ServerSentEvent>`; Spring MVC streams it asynchronously. |
| 2 | `ChatService#chat` | No id → `conversations.create` (title = first 80 chars). With id → `exists(tenant, id)` or `ConversationNotFoundException` (404, so ids of other tenants are indistinguishable from missing ones). |
| 3 | `ChatService#route` | `LlmIntentClassifier`: system prompt `prompts/router.st`, temperature 0, structured output into `RouteDecision(agent, reason)`. Exception or null → `KeywordRouter`. |
| 4 | `ChatService` | `Flux.concat(Started, runtime.run(...))`: the client always learns the conversation id and agent first. |
| 5 | `SpringAiAgentRuntime#run` | New `ChatTrace`. Request: `system(sp -> sp.param("today", …))`, user message, advisor params (`CONVERSATION_ID`, tenant, trace), `toolContext(tenant, trace)`, `.stream().content()`. |
| 6 | `MessageChatMemoryAdvisor` | Before: loads the last 20 messages of the conversation into the prompt. After the stream completes: saves user message + aggregated answer. |
| 7 | Tool calls | The model asks for a tool → Spring AI runs the `@Tool` method with JSON arguments mapped to Java parameters, plus the `ToolContext` (hidden from the model). The tool tells the trace (`tool` event), reads the tenant, calls `QueryInvoicesUseCase`, the result goes back to the model as JSON. |
| 8 | Document Q&A | Instead of tools, the RAG advisor retrieves; `HybridDocumentRetriever` also records the chunks in the trace. |
| 9 | End | Tokens and trace events are merged; when tokens complete, the trace sink completes and `Completed(answer, citations from trace sources, tool names)` is appended. Any error → a single `Failed` event (the HTTP status is already 200 once streaming started). |

## 4. Spring AI features used in P4

| Feature | Where |
|---|---|
| Tool calling with `@Tool` / `@ToolParam` (names, descriptions, optional params) | `adapter/out/llm/tools/*` |
| `ToolContext` for hidden, per-request values (tenant, listener) | `ToolSupport`, `SpringAiAgentRuntime` |
| `defaultTools(...)` per `ChatClient`; `ToolCallbacks.from(...)` to inspect definitions in tests | runtime, `AgentToolsTest` |
| Chat memory: `MessageWindowChatMemory`, `MessageChatMemoryAdvisor`, `ChatMemory.CONVERSATION_ID` | runtime |
| Custom `ChatMemoryRepository` (`OrderedMongoChatMemoryRepository`) picked up by the `ChatMemory` auto-configuration | `OrderedMongoChatMemoryRepository`, `SpringAiChatHistory` |
| Streaming: `.stream().content()` → `Flux<String>` | runtime |
| Structured output for routing: `.call().entity(RouteDecision.class)` with an enum field | `LlmIntentClassifier` |
| `defaultSystem(Resource)` + per-request `system(sp -> sp.param(...))` template params | runtime |
| `defaultOptions(ChatOptions.builder().temperature(0.0))` | classifier |
| Composing advisors: memory + `RetrievalAugmentationAdvisor` on the Q&A agent | runtime |

Patterns: **routing** (classifier → specialised agent), **strategy** (one client per agent), **tool use** (agent decides which typed function to call), **anti-corruption** (tools return trimmed records like `Passage`).

## 5. Configuration

| Property | Default | Purpose |
|---|---|---|
| `prompts/router.st`, `prompts/agents/*.st` | – | Router and agent instructions (EN, answers follow the user's language) |
| `auditflow.rag.*` | as P3 | Used by the Q&A agent too |

## 6. Tests

| Test | Type | Covers |
|---|---|---|
| `InvoiceQueryServiceTest` | unit | Findings by id or number, 404, default period, range checks, VAT checks |
| `InvoiceControllerTest`, `ChatControllerTest` | `@WebMvcTest` | JSON shapes, 400/404, SSE event names via async dispatch |
| `InvoiceQueryIntegrationTest` | Testcontainers Mongo | Filters, tenant isolation, exact `Decimal128` sums per month and supplier |
| `ChatServiceTest`, `KeywordRouterTest` | unit | Ownership, routing fallback, validation; EN/IT routing table |
| `AgentToolsTest` | unit | Tenant from context, limits clamped, lenient dates, snake_case tool names, `ToolContext` not in the JSON schema |
| `LlmIntentClassifierTest` | unit, mocked `ChatModel` | Structured route, system prompt, temperature 0 |
| `SpringAiAgentRuntimeTest` | unit, mocked streaming `ChatModel` | Token order, `Completed`, per-agent tools in the request, memory across turns, citations for Q&A, error → `Failed` |
| `ChatIntegrationTest` | Testcontainers Mongo, stubbed `ChatModel` | Full SSE turn, history from `chat_memory` in order, delete, foreign id → 404 |

The model's real tool choice is not tested in CI (no model). P6 adds evaluations for routing and answers on a golden set.

## 7. Interview Q&A

**Q: How does tool calling work in Spring AI?**
`@Tool` methods are turned into `ToolCallback`s with a JSON schema generated from the parameters (`@ToolParam` descriptions, required flags). The schemas go to the model with the prompt; when the model answers with a tool call, Spring AI deserialises the arguments, invokes the method, sends the result back, and loops until the model produces text. A `ToolContext` parameter is filled by the framework and never appears in the schema, which is how I pass the tenant safely.

**Q: Why several agents and a router instead of one agent with all tools?**
Small local models choose tools better from a short list with focused instructions. The router is one cheap structured-output call at temperature 0, and if it fails a keyword router decides, so the chat never breaks on routing. Each agent is a `ChatClient` built once with its own prompt and tools (ADR 0010).

**Q: Why typed tools instead of letting the model write MongoDB queries?**
Security and reliability. With typed tools the model only fills parameters; the query is fixed, tenant-scoped and bounded. A model-written pipeline could drop the tenant filter, use `$out`/`$merge`, or scan everything, and local models often write invalid pipelines. New analytics cost a new tool, which is a fair trade.

**Q: How does chat memory work, and where is it stored?**
`MessageChatMemoryAdvisor` loads the last N messages for the conversation id (advisor param) before the call and appends the new user/assistant messages after it. `MessageWindowChatMemory` keeps the window; the repository is our own `OrderedMongoChatMemoryRepository` (`chat_memory`): one document per conversation with an ordered array. We first used Spring AI's `MongoChatMemoryRepository`, but it writes one document per message stamped with `Instant.now()`; a user and assistant message saved in the same millisecond tie on the sort key, and CI caught the history coming back as ASSISTANT, USER. Good interview story: implement the interface, keep the advisor. A separate `conversations` collection stores which tenant owns which id, and every history/delete call checks it.

**Q: How do you stream tokens and tool events to the browser?**
`.stream().content()` gives a `Flux<String>`; I map tokens to events and merge them with a per-request sink fed by the tools, then append a final event with citations. Spring MVC returns `Flux<ServerSentEvent>` as `text/event-stream`. Errors after the stream started cannot change the HTTP status, so they become an `error` event.

**Q: How would you protect the tools from prompt injection in documents?**
The tools are read-only and tenant-bound, so injected text cannot write data or cross tenants. Arguments are validated (dates, limits, ranges) and errors return to the model as messages. P5 adds guardrails: PII redaction before hosted models, an audit advisor that logs every call, and a safeguard advisor for blocked topics.

## 8. Known limits (next phases)
- Tenant still comes from configuration; OAuth2/JWT with tenant claims is P5.
- No semantic cache or PII redaction yet (P5); no token/latency metrics yet (P6).
- History is capped at 20 messages; no summarisation of long conversations.
- Router accuracy is not measured yet (P6 golden set).
