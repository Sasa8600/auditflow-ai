# 0010. Routed agents with typed, read-only tools (no model-written queries)

- **Status:** Accepted
- **Date:** 2026-12-01

## Context
P4 adds a chat where users ask about invoices, compliance and spend in English or Italian. One general prompt with every tool gets confused on a local 8B model (too many tools, mixed instructions). The architecture draft proposed "Text-to-Mongo" for the spend analyst, i.e. the model writes aggregation pipelines. Model-written queries are an injection and data-leak risk (another tenant, `$out`, unbounded scans), hard to test, and local models write invalid pipelines often.

## Decision
- **Routing pattern:** an `IntentClassifier` (structured output, temperature 0) picks one of four agents: `DOCUMENT_QA` (RAG, no tools), `INVOICE_VALIDATOR`, `COMPLIANCE_CHECKER`, `SPEND_ANALYST`. If the classifier fails or returns nothing, a deterministic EN/IT `KeywordRouter` decides, so chat survives a slow or missing model.
- **One `ChatClient` per agent**, built once: own system prompt (`prompts/agents/*.st`), own small tool set, shared `MessageChatMemoryAdvisor`.
- **Typed tools instead of Text-to-Mongo:** `@Tool` methods (`find_invoices`, `invoice_findings`, `monthly_spend_summary`, `top_suppliers`, `check_vat`, `search_documents`) with simple parameters (ISO date strings, names, limits). They call the same `QueryInvoicesUseCase` as the REST API: read-only, bounded (limits ≤ 20, ranges ≤ 5 years), Decimal128 sums.
- **Tenant from `ToolContext`, never from the model:** the runtime puts the tenant in the tool context; tools throw without it.
- **Chat memory in MongoDB** via a custom Spring AI `ChatMemoryRepository` (`OrderedMongoChatMemoryRepository`, collection `chat_memory`, one document per conversation with an ordered `messages` array; Spring AI's `MongoChatMemoryRepository` stores one document per message with `Instant.now()` and messages saved in the same millisecond come back in random order) + `MessageWindowChatMemory` (20 messages); a `conversations` collection records which tenant owns which conversation id.
- **Streaming over SSE** (`meta`, `token`, `tool`, `final`, `error`): tool calls are pushed into the same stream from a per-request trace, citations are computed from the retrieved chunks at the end.

## Alternatives considered
- **Single agent with all tools:** simplest, but worse tool choice on small local models and a long system prompt on every call.
- **Text-to-Mongo with an allow-list validator:** flexible ad-hoc analytics, but larger attack surface and lower reliability; can be added later as one more tool behind a strict validator if users need it.
- **Orchestrator–workers / agent handoffs:** more capable for multi-step tasks, but more model calls per message; routing is enough for the current questions.
- **JDBC chat memory in Postgres:** works, but conversations belong with the other user data in MongoDB.

## Consequences
- ➕ Small prompts and tool sets per agent; behaviour is testable per agent; no query injection surface.
- ➕ Chat keeps working with the keyword router when the classifier fails.
- ➖ One extra model call per message for routing (≈ 0.5–1 s locally); a misrouted question gets the wrong tools (the agent then says it cannot answer).
- ➖ New analytics need a new typed tool instead of a prompt change.
