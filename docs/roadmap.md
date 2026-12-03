# Roadmap

All of P1–P8 is on `main`. The release column is the planned tag: no `vX.Y.Z` tag has been pushed yet, so the release workflow has not run (push `v1.0.0` to publish images and the chart).

| Phase | Scope | Release |
|---|---|---|
| **P1** Skeleton + ingestion ✅ | Multi-module build, quality gates, CI, Docker Compose, upload → Mongo → Kafka → worker, DLQ, provider switch hello-world | `v0.1.0` |
| **P2** Extraction ✅ | FatturaPA XML parser, PDF/vision structured output, validation ([walkthrough](p2-code-walkthrough.md), [ADR 0008](adr/0008-deterministic-parsing-first-llm-extraction-fallback.md)) | `v0.2.0` |
| **P3** Hybrid RAG ✅ | Chunking, embeddings, pgvector + FTS, rank fusion, citations ([walkthrough](p3-code-walkthrough.md)) | `v0.3.0` |
| **P4** Agents + tools ✅ | LLM router with keyword fallback, 4 agents (document Q&A, invoice validator, compliance checker, spend analyst), `@Tool`s, chat memory, SSE streaming ([walkthrough](p4-code-walkthrough.md)) | `v0.4.0` |
| **P5** MCP, guardrails, cache ✅ | MCP server, PII redaction + SafeGuard + audit advisors, Redis semantic answer cache, TOON tool results ([walkthrough](p5-code-walkthrough.md), [ADR 0011](adr/0011-guardrail-and-audit-advisors-and-mcp-server.md), [ADR 0012](adr/0012-semantic-answer-cache-behind-a-port.md)) | `v0.5.0` |
| **P6** Evals + observability ✅ | Golden set, Spring AI evaluators, live-eval workflow, OTel traces + metrics, Grafana dashboard ([walkthrough](p6-code-walkthrough.md), [ADR 0013](adr/0013-golden-set-evals-and-otel-observability.md)) | `v0.6.0` |
| **P7** Angular UI ✅ | Upload, chat with citations, agent trace, invoices, eval + audit view (EN/IT) ([walkthrough](p7-code-walkthrough.md), [ADR 0014](adr/0014-angular-ui-signals-runtime-i18n-same-origin.md)) | `v0.7.0` |
| **P8** Deploy ✅ | Helm + kind, Terraform (AKS/EKS), release pipeline, OAuth2 roles + tenant claim ([walkthrough](p8-code-walkthrough.md), [ADR 0015](adr/0015-jwt-resource-server-roles-and-tenant-claim.md), [ADR 0016](adr/0016-helm-chart-and-terraform-for-aks-and-eks.md)) | `v1.0.0` |
| Next | OIDC login (PKCE) in the Angular UI, document list + SSE status endpoints, GDPR export/erase endpoints | – |
| Optional | Payments ledger module, LoRA fine-tune, voice | – |
