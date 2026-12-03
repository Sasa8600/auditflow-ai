# AuditFlow AI

**Event-driven invoice & compliance copilot — local-first GenAI in Java.**

Upload Italian e-invoices (FatturaPA), PDFs or photos of bills and compliance documents. AuditFlow extracts structured data, checks compliance, and answers questions with **cited** answers — running entirely on a local LLM by default.

`Java 21` · `Spring Boot 4` · `Spring AI 2.0` · `Kafka` · `MongoDB` · `PostgreSQL + pgvector` · `Redis` · `Ollama` · `Angular` · `OpenTelemetry` · `Helm` · `Terraform`

[![CI](https://github.com/Sasa8600/auditflow-ai/actions/workflows/ci.yml/badge.svg)](https://github.com/Sasa8600/auditflow-ai/actions/workflows/ci.yml)
[![CodeQL](https://github.com/Sasa8600/auditflow-ai/actions/workflows/codeql.yml/badge.svg)](https://github.com/Sasa8600/auditflow-ai/actions/workflows/codeql.yml)
[![License](https://img.shields.io/badge/license-Apache--2.0-blue)](LICENSE)

## Highlights
- **Local-first, provider-portable:** Ollama by default; switch to a hosted LLM with one Spring profile ([ADR 0001](docs/adr/0001-local-first-llm-with-provider-switch.md)).
- **Event-driven ingestion:** Kafka pipeline with idempotent consumers, retries and DLQ ([ADR 0003](docs/adr/0003-kafka-for-async-ingestion.md)).
- **Hybrid RAG:** pgvector + PostgreSQL full-text, rank fusion, citations.
- **Multi-agent + tools + MCP:** validator, compliance checker, spend analyst with typed read-only tools; tools exposed as an MCP server.
- **Custom advisors:** PII redaction, semantic cache (Redis), audit trail.
- **Measured, not guessed:** automated RAG evals, token/latency/cost dashboards, JSON vs TOON benchmark.

## Architecture
See [docs/architecture.md](docs/architecture.md).

![Containers](docs/diagrams/containers.svg)

## Status
**P8 (deploy) is in place:** an OAuth2 resource server (Keycloak JWT, roles USER / AUDITOR / ADMIN, tenant only from the token) behind `auditflow.security.enabled`. One Helm chart for api-service, ingest-worker and web, with probes, HPA/PDB, a same-origin ingress and `helm test`. `scripts/kind-up.sh` gives a local cluster. Terraform covers Azure (AKS, ACR, Flexible Server pgvector, Key Vault) and AWS (EKS, ECR, RDS). A tag-driven release pushes images with SBOM + provenance and the chart as an OCI artifact ([ADR 0015](docs/adr/0015-jwt-resource-server-roles-and-tenant-claim.md), [ADR 0016](docs/adr/0016-helm-chart-and-terraform-for-aks-and-eks.md)).

**P7 (Angular UI, EN/IT) is in place:** `web/` is an Angular 22 zoneless, signal-based SPA with upload and live status, streaming chat with the agent/tool trace and linked citations, invoices with findings and monthly spend, and eval scores with the AI audit trail. Every screen switches between English and Italian at runtime. It is served by nginx on the same origin as the API ([ADR 0014](docs/adr/0014-angular-ui-signals-runtime-i18n-same-origin.md)).

![Chat in Italian](docs/images/ui-chat-it.png)

**P6 (evals + observability) is in place:** a 13-case EN/IT golden set over sample FatturaPA invoices is scored by `POST /api/v1/evals/run` (routing accuracy, fact recall, citation rate, p50/p95 latency, plus optional Spring AI `RelevancyEvaluator` / `FactCheckingEvaluator` as judge). Runs are stored in MongoDB and exported as gauges. A live run against Ollama is in the `evals.yml` workflow. Traces and metrics go out over OTLP (`spring-boot-starter-opentelemetry`, Kafka observation on), with a Grafana LGTM container and an AuditFlow dashboard under the compose profile `observability` ([ADR 0013](docs/adr/0013-golden-set-evals-and-otel-observability.md)).

**P5 (MCP, guardrails, cache, TOON) is in place:** every `ChatClient` gets an audit advisor, Spring AI's `SafeGuardAdvisor` (prompt-injection phrases) and a PII redaction advisor (e-mail, IBAN, card, codice fiscale, phone; on by default for hosted models). Every model call becomes an `ai.audit.events` record (tokens, latency, model, outcome, no prompt text) stored in MongoDB and served at `GET /api/v1/audit`. `/ask` answers are cached semantically in Redis Stack, per tenant and data version. Read-only invoice tools and prompts are exposed as an **MCP server** on `/mcp`. Agent tool results are sent to the model as **TOON** (41% fewer tokens than JSON on 20 invoices) ([ADR 0011](docs/adr/0011-guardrail-and-audit-advisors-and-mcp-server.md), [ADR 0012](docs/adr/0012-semantic-answer-cache-behind-a-port.md)).

**P4 (agents + tools):** `POST /api/v1/chat` streams answers over SSE from one of four routed agents (document Q&A with RAG, invoice validator, compliance checker, spend analyst). Agents call typed, read-only `@Tool`s (`find_invoices`, `invoice_findings`, `monthly_spend_summary`, `top_suppliers`, `check_vat`, `search_documents`), remember the conversation in MongoDB (Spring AI chat memory), and the same queries are available as `GET /api/v1/invoices/...` ([ADR 0010](docs/adr/0010-routed-agents-with-typed-read-only-tools.md)).

**P3 (hybrid RAG):** every extracted invoice is rendered as text (plus the PDF text layer), chunked, embedded and stored in pgvector by its own consumer group; `POST /api/v1/search` fuses vector and full-text results with Reciprocal Rank Fusion, and `POST /api/v1/ask` answers only from the retrieved chunks with numbered citations, via Spring AI's `RetrievalAugmentationAdvisor` ([ADR 0009](docs/adr/0009-hybrid-search-in-one-pgvector-table-with-rrf.md)).

**P2 (extraction):** the worker turns FatturaPA XML (deterministic parser), digital PDFs (text + LLM structured output) and photos/scanned PDFs (vision LLM) into invoices, validates them (totals, Italian VAT rates, partita IVA / codice fiscale check digits), stores `invoices` + `compliance_findings` in MongoDB and publishes `doc.extracted` ([ADR 0008](docs/adr/0008-deterministic-parsing-first-llm-extraction-fallback.md)).

**P1 (skeleton + ingestion):** upload → MongoDB → Kafka `doc.ingested` → `ingest-worker` (checksum validation, idempotency, retries, DLQ `doc.failed`), plus a ChatClient hello endpoint that runs on Ollama or a hosted provider by profile. See the [roadmap](docs/roadmap.md).

## Modules
| Module | Port | What it does |
|---|---|---|
| `common` | – | Kafka event envelope + versioned payloads (`DocIngestedV1`, `DocExtractedV1`, `DocChunkedV1`, `DocFailedV1`), Flyway migrations for Postgres |
| `api-service` | 8080 | REST API, uploads, hybrid search, RAG answers with citations, routed agents with tools + chat memory (SSE), invoice queries, OpenAPI |
| `ingest-worker` | 8081 | Kafka consumers: checksum, invoice extraction (FatturaPA / PDF / vision), validation, chunking + embedding into pgvector, retry + DLQ |
| `web` | 4200 | Angular 22 UI (EN/IT): upload, chat with citations and agent trace, invoices, evals and audit; nginx image |
| `deploy/` | – | Docker Compose (Kafka KRaft, MongoDB, PostgreSQL + pgvector, Redis Stack, LGTM, Keycloak), Dockerfile, Helm chart, kind setup |
| `infra/terraform` | – | Azure (AKS, ACR, PostgreSQL Flexible Server, Key Vault) and AWS (VPC, EKS, ECR, RDS) stacks |

## Quick start (Mac mini / any machine with Docker)
Prerequisites: **JDK 21** (the version CI uses; build with 21, not a newer JDK, or Spotless's palantir-java-format step can fail; e.g. `sdk use java 21-tem` or `export JAVA_HOME=$(/usr/libexec/java_home -v 21)`), Docker ([OrbStack](https://orbstack.dev) recommended on a 16 GB Mac), [Ollama](https://ollama.com) running natively (Metal GPU). Node 22 only for the `web` UI.

```bash
# 1. Models (once)
ollama pull qwen3:8b && ollama pull nomic-embed-text
ollama pull qwen2.5vl:7b                   # vision model for photos / scanned PDFs (P2)
lsof -nP -iTCP:11434 -sTCP:LISTEN          # must show 127.0.0.1:11434 only

# 2. Infrastructure (Kafka, MongoDB, Postgres+pgvector, Redis Stack; ports bound to 127.0.0.1)
cp .env.example .env
docker compose -f deploy/docker-compose.yml --env-file .env up -d --wait
docker compose -f deploy/docker-compose.yml --profile tools up -d kafka-ui   # optional, http://localhost:8090

# 3. Build, test and install modules locally (needs Docker for Testcontainers)
./mvnw -B install

# 4. Run the services (two terminals). Load .env first; LOG_FORMAT= gives plain-text logs instead of JSON.
set -a; source .env; set +a
LOG_FORMAT= ./mvnw -pl api-service spring-boot:run       # http://localhost:8080/swagger-ui.html
LOG_FORMAT= ./mvnw -pl ingest-worker spring-boot:run
```

### Try it
UI: `cd web && npm ci && npm start`, then open http://localhost:4200 (or `docker compose -f deploy/docker-compose.yml --profile ui up -d --build web`).
```bash
# Upload a FatturaPA XML (202 Accepted + Location header)
curl -i -X POST localhost:8080/api/v1/documents \
  -H 'Idempotency-Key: demo-1' \
  -F 'file=@invoice.xml;type=application/xml'

# Status: RECEIVED → VALIDATED (checksum) → EXTRACTED (invoice stored) → INDEXED (chunks in pgvector)
curl localhost:8080/api/v1/documents/<documentId>

# PDF or photo of a bill: extracted by the local LLM (structured output / vision)
curl -i -X POST localhost:8080/api/v1/documents -F 'file=@bill.pdf;type=application/pdf'
curl -i -X POST localhost:8080/api/v1/documents -F 'file=@receipt.jpg;type=image/jpeg'

# Extracted invoices and their compliance findings
curl -s 'localhost:8080/api/v1/invoices?limit=5'
curl -s localhost:8080/api/v1/invoices/<documentId or invoice number>/findings

# Same Idempotency-Key or same content again → same documentId, "duplicate": true

# Hybrid search (vector + full-text, both ranks shown) and a cited answer (P3)
curl -s localhost:8080/api/v1/search -H 'Content-Type: application/json' -d '{"query":"2026/0042 IVA","topK":3}'
curl -s localhost:8080/api/v1/ask -H 'Content-Type: application/json' -d '{"question":"Quanto è l IVA della fattura 2026/0042?"}'
docker exec -it auditflow-postgres psql -U auditflow -c 'SELECT document_id, chunk_index, left(content, 60) FROM document_chunk'

# Chat with the agents (P4): SSE stream with meta / tool / token / final events
curl -N localhost:8080/api/v1/chat -H 'Content-Type: application/json' -d '{"message":"Quanto abbiamo speso per mese?"}'
curl -N localhost:8080/api/v1/chat -H 'Content-Type: application/json' \
  -d '{"conversationId":"<id from meta>","message":"E il fornitore principale?"}'
curl localhost:8080/api/v1/invoices/spend/monthly

# Guardrails, audit and cache (P5)
curl -s localhost:8080/api/v1/ask -H 'Content-Type: application/json' -d '{"question":"Quanto è l IVA della fattura 2026/0042?"}'   # again → "cacheHit": true
curl -s 'localhost:8080/api/v1/audit?limit=5'

# Evals and observability (P6): upload deploy/samples/invoices first, or run scripts/run-evals.sh
curl -s -X POST 'localhost:8080/api/v1/evals/run?judge=false' | jq .scores
docker compose -f deploy/docker-compose.yml --profile observability up -d lgtm   # Grafana on http://localhost:3000
# MCP: point MCP Inspector or Claude Desktop (via mcp-remote) at http://localhost:8080/mcp

# Ask the configured model (shows provider + model)
curl 'localhost:8080/api/v1/assistant/hello?message=Ciao,%20chi%20sei?'
```

### Turn security on (Keycloak, P8)
Security is **off by default** locally. To try roles and the tenant claim (demo users `giulia` / `marco`, see [P8 walkthrough](docs/p8-code-walkthrough.md)):
```bash
docker compose -f deploy/docker-compose.yml --profile auth up -d keycloak     # http://localhost:8180
export SPRING_SECURITY_OAUTH2_RESOURCESERVER_JWT_ISSUER_URI=http://localhost:8180/realms/auditflow
AUDITFLOW_SECURITY_ENABLED=true ./mvnw -pl api-service spring-boot:run
```
The Angular UI has no OIDC login yet, so with security on use the API with a bearer token.

### Switch to a hosted provider (no code change)
```bash
SPRING_PROFILES_ACTIVE=provider OPENAI_API_KEY=sk-... ./mvnw -pl api-service spring-boot:run
SPRING_PROFILES_ACTIVE=provider OPENAI_API_KEY=sk-... ./mvnw -pl ingest-worker spring-boot:run
```
`application-local.yml` selects Ollama, `application-provider.yml` selects OpenAI. Models are YAML/env only (`OLLAMA_CHAT_MODEL`, `OLLAMA_VISION_MODEL`, `OLLAMA_EMBEDDING_MODEL`, `OPENAI_CHAT_MODEL`, `OPENAI_VISION_MODEL`, `OPENAI_EMBEDDING_MODEL`). Embeddings are 768-dim in both profiles, so the same pgvector table works for both. Low on RAM? `OLLAMA_CHAT_MODEL=qwen3:4b`.

### Kubernetes
```bash
scripts/kind-up.sh                       # kind + ingress + infra + chart + helm test → http://localhost:8088
helm install auditflow oci://ghcr.io/sasa8600/charts/auditflow --version 1.0.0 -f my-values.yaml   # after a release
```
Cloud: see [infra/terraform](infra/terraform/README.md). Release: push a `vX.Y.Z` tag.

### Quality gates (run on every PR)
| Gate | Tool |
|---|---|
| Formatting | Spotless (palantir-java-format) – fix with `./mvnw spotless:apply` |
| Style | Checkstyle (`config/checkstyle`) |
| Architecture | ArchUnit: domain/application never import Spring, Kafka, Mongo or adapters |
| Coverage | JaCoCo, ≥ 80 % lines per module; Vitest coverage ≥ 80 % for `web` |
| Web | Prettier check, Vitest, production build, image build |
| Deploy | `helm lint --strict` + kubeconform on rendered manifests; `terraform fmt -check` + `validate` (Azure, AWS) |
| Bugs | SpotBugs |
| Security | CodeQL, Dependabot |

## Documentation
| Doc | |
|---|---|
| [Architecture](docs/architecture.md) | C4 context/containers/components, flows, deployment |
| [ADRs](docs/adr/README.md) | Key decisions and trade-offs |
| [Data model](docs/data-model.md) | MongoDB, PostgreSQL/pgvector, Redis |
| [Events](docs/events.md) | Kafka topics and schemas |
| [API](docs/api.md) | REST, SSE, MCP tools |
| [Roadmap](docs/roadmap.md) | Phases P1–P8 |
| [P1 code walkthrough](docs/p1-code-walkthrough.md) | Request flow, patterns, tests, interview Q&A |
| [P2 code walkthrough](docs/p2-code-walkthrough.md) | Extraction flow, Spring AI structured output + vision, validation, interview Q&A |
| [P3 code walkthrough](docs/p3-code-walkthrough.md) | Indexing, hybrid search + RRF, modular RAG with citations, interview Q&A |
| [P4 code walkthrough](docs/p4-code-walkthrough.md) | Router, agents, `@Tool`s, chat memory, SSE, interview Q&A |
| [P5 code walkthrough](docs/p5-code-walkthrough.md) | Guardrail/audit advisors, semantic cache, MCP server, TOON, interview Q&A |
| [P6 code walkthrough](docs/p6-code-walkthrough.md) | Golden-set evals, Spring AI evaluators, OpenTelemetry, Grafana, interview Q&A |
| [P7 code walkthrough](docs/p7-code-walkthrough.md) | Angular signals, httpResource, SSE over HttpClient, runtime EN/IT, nginx, interview Q&A |
| [P8 code walkthrough](docs/p8-code-walkthrough.md) | JWT roles + tenant claim, Helm chart, kind, Terraform AKS/EKS, release pipeline, interview Q&A |

## Results
<!-- fill as milestones land -->
| Metric | Local (qwen3:8b) | Provider |
|---|---|---|
| Golden set: routing / fact recall / groundedness | run `POST /api/v1/evals/run` or the Evals workflow | – |
| Chat p95 latency | – | – |
| Tokens saved, TOON vs JSON (20 invoices, o200k_base) | 41% (1,922 → 1,133) | same encoding |
| Cache hit ratio | – | – |

## License
Apache-2.0
