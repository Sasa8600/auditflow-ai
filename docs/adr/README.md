# Architecture Decision Records

Format: [MADR](https://adr.github.io/madr/)-style. One decision per file, never edited after `Accepted` (supersede instead).

| # | Title | Status |
|---|---|---|
| [0001](0001-local-first-llm-with-provider-switch.md) | Local-first LLM with configuration-only provider switch | Accepted |
| [0002](0002-polyglot-persistence-mongodb-and-pgvector.md) | Polyglot persistence: MongoDB + PostgreSQL/pgvector | Accepted |
| [0003](0003-kafka-for-async-ingestion.md) | Kafka for asynchronous document ingestion | Accepted |
| [0004](0004-hexagonal-multi-module-structure.md) | Hexagonal architecture in a Maven multi-module repo | Accepted |
| [0005](0005-spring-ai-as-llm-framework.md) | Spring AI 2.0 as the LLM framework | Accepted |
| [0006](0006-toon-for-llm-input-context.md) | TOON for LLM input context, JSON for outputs | Accepted |
| [0007](0007-semantic-cache-as-custom-advisor.md) | Semantic cache as a custom ChatClient advisor | Superseded by 0012 |
| [0008](0008-deterministic-parsing-first-llm-extraction-fallback.md) | Deterministic parsing first, LLM structured output as fallback | Accepted |
| [0009](0009-hybrid-search-in-one-pgvector-table-with-rrf.md) | Hybrid search in one pgvector table, fused with Reciprocal Rank Fusion | Accepted |
| [0010](0010-routed-agents-with-typed-read-only-tools.md) | Routed agents with typed, read-only tools (no model-written queries) | Accepted |
| [0011](0011-guardrail-and-audit-advisors-and-mcp-server.md) | Guardrail and audit advisors on every ChatClient, MCP server as an inbound adapter | Accepted |
| [0012](0012-semantic-answer-cache-behind-a-port.md) | Semantic answer cache behind an application port (supersedes 0007) | Accepted |
| [0013](0013-golden-set-evals-and-otel-observability.md) | Golden-set evals in the app, OpenTelemetry for traces and metrics | Accepted |
| [0014](0014-angular-ui-signals-runtime-i18n-same-origin.md) | Angular UI: zoneless signals, runtime EN/IT switch, same-origin nginx proxy | Accepted |
| [0015](0015-jwt-resource-server-roles-and-tenant-claim.md) | JWT resource server: Keycloak roles, tenant only from the token, off by default | Accepted |
| [0016](0016-helm-chart-and-terraform-for-aks-and-eks.md) | One Helm chart, kind for local Kubernetes, Terraform for AKS and EKS | Accepted |

New ADR: copy `template.md`, next number, open a PR.
