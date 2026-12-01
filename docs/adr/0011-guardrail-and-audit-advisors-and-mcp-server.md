# 0011. Guardrail and audit advisors on every ChatClient, MCP server as an inbound adapter

- **Status:** Accepted
- **Date:** 2026-12-01

## Context
P5 makes the copilot safe to point at a hosted model and usable from other AI tools:
- Invoices contain personal data (e-mail, phone, IBAN, personal codice fiscale). With the `provider` profile it would leave the machine.
- Auditors need to know which model answered, for which tenant, with how many tokens, and whether a guardrail fired, without storing prompts.
- Prompt-injection phrases ("ignore previous instructions") should be refused before they reach any model.
- MCP clients (Claude Desktop, IDEs, other agents) should reuse the same read-only invoice capabilities as the REST API and the agents.
- The P4 docs planned OAuth2 for P5. There is no UI yet to log in from, and Keycloak belongs with the deployment work.

## Decision
- **Advisors added through a `ChatClientCustomizer`**, so every `ChatClient.Builder` Spring creates gets them and no adapter can forget them. Order (request side):
  1. `AuditAdvisor` (`HIGHEST_PRECEDENCE + 50`): times the call, then emits one `AuditRecord`.
  2. `SafeGuardAdvisor` (Spring AI, `HIGHEST_PRECEDENCE + 100`): refuses configured EN/IT injection phrases without calling the model, before chat memory stores anything.
  3. Memory, RAG and the other advisors.
  4. `PiiRedactionAdvisor` (`LOWEST_PRECEDENCE - 1000`): masks system and user text right before the model. Because it runs last, RAG context and history are masked too.
- **PII redaction**: a pure regex redactor in the domain. It covers e-mail, IBAN, Luhn-checked payment cards, personal codice fiscale and Italian phone numbers. The **partita IVA is kept**: it is public company data and the agents need it.
  - Modes: `OFF`, `PROVIDER_ONLY` (default; local Ollama sees raw text) and `ALWAYS`.
- **Audit trail**:
  - The record holds metadata only: tenant, operation, agent, provider, model, prompt SHA-256, token usage, latency, PII count, cited chunk ids and outcome (`OK`/`BLOCKED`/`ERROR`).
  - It is published asynchronously to `ai.audit.events` (key = tenant).
  - A consumer in api-service stores it idempotently in Mongo `ai_audit_events`, with a 30-day TTL index (GDPR storage limitation). It is served by `GET /api/v1/audit`.
  - Cache hits are audited by the application service, because no model call happens.
- **MCP server**:
  - `spring-ai-starter-mcp-server-webmvc`, Streamable HTTP on `/mcp`.
  - `@McpTool` methods with read-only hints, plus `@McpPrompt` templates, live in `adapter.in.mcp`. They are an inbound adapter like a REST controller and call the same use cases.
  - MCP tool results stay JSON for clients.
- **Tenant for MCP and REST stays configuration-based** (`auditflow.mcp.tenant`, `auditflow.upload.default-tenant`). OAuth2/JWT with a tenant claim moves to P8 together with Keycloak in the Helm chart.
  - Until then the MCP endpoint must stay on `127.0.0.1` or behind the tunnel, the same rule as Ollama.

## Alternatives considered
- **Redaction inside each adapter:** easy to forget on a new `ChatClient`. A customizer applies it to all of them.
- **NER/LLM-based PII detection:** better recall for names, but slow and itself needs a model. Regex is deterministic, testable and good enough for structured identifiers.
- **Synchronous audit write to Mongo in the request:** simpler, but it adds latency and fails answers when Mongo is slow. Kafka also lets other consumers (SIEM) subscribe.
- **Exposing the P4 `@Tool` beans directly through MCP:** less code, but those tools take the tenant from `ToolContext`, which MCP does not fill. A separate inbound adapter keeps the boundary clear.

## Consequences
- ➕ One place defines the AI safety chain; hosted models never see the masked identifiers; every call is traceable.
- ➕ Any MCP client can use AuditFlow without custom integration.
- ➖ Tool results inside the tool-calling loop are not redacted (they go model ↔ tool inside the `ChatModel`); they come from the tenant's own invoices. A `ToolCallAdvisor`-based loop could redact them later.
- ➖ Regex misses names and free-form addresses; phrase blocking is easy to paraphrase around. Both are first lines of defence, not guarantees.
- ➖ MCP and REST are single-tenant until P8.
