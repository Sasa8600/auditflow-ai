# AuditFlow AI

**Event-driven invoice & compliance copilot — local-first GenAI in Java.**

Upload Italian e-invoices (FatturaPA), PDFs or photos of bills and compliance documents. AuditFlow extracts structured data, checks compliance, and answers questions with **cited** answers — running entirely on a local LLM by default.

`Java 21` · `Spring Boot 4` · `Spring AI 2.0` · `Kafka` · `MongoDB` · `PostgreSQL + pgvector` · `Redis` · `Ollama` · `Angular` · `OpenTelemetry` · `Helm` · `Terraform`

<!-- badges: CI · coverage · SonarCloud · license -->

## Highlights
- **Local-first, provider-portable:** Ollama by default; switch to a hosted LLM with one Spring profile ([ADR 0001](docs/adr/0001-local-first-llm-with-provider-switch.md)).
- **Event-driven ingestion:** Kafka pipeline with idempotent consumers, retries and DLQ ([ADR 0003](docs/adr/0003-kafka-for-async-ingestion.md)).
- **Hybrid RAG:** pgvector + PostgreSQL full-text, rank fusion, citations.
- **Multi-agent + tools + MCP:** validator, compliance checker, spend analyst (safe Text-to-Mongo); tools exposed as an MCP server.
- **Custom advisors:** PII redaction, semantic cache (Redis), audit trail.
- **Measured, not guessed:** automated RAG evals, token/latency/cost dashboards, JSON vs TOON benchmark.

## Architecture
See [docs/architecture.md](docs/architecture.md).

![Containers](docs/diagrams/containers.svg)

## Quick start (local)
Prerequisites: Java 21, Docker (OrbStack/Docker Desktop), [Ollama](https://ollama.com).
```bash
ollama pull qwen3:8b && ollama pull nomic-embed-text
cp .env.example .env
docker compose -f deploy/docker-compose.yml up -d
./mvnw spring-boot:run -pl api-service        # http://localhost:8080/swagger-ui.html
./mvnw spring-boot:run -pl ingest-worker
cd ui && npm ci && npm start                  # http://localhost:4200
```
Use a hosted provider instead: `SPRING_PROFILES_ACTIVE=provider OPENAI_API_KEY=… ./mvnw spring-boot:run -pl api-service`

## Documentation
| Doc | |
|---|---|
| [Architecture](docs/architecture.md) | C4 context/containers/components, flows, deployment |
| [ADRs](docs/adr/README.md) | Key decisions and trade-offs |
| [Data model](docs/data-model.md) | MongoDB, PostgreSQL/pgvector, Redis |
| [Events](docs/events.md) | Kafka topics and schemas |
| [API](docs/api.md) | REST, SSE, MCP tools |
| [Roadmap](docs/roadmap.md) | Phases P1–P8 |

## Results
<!-- fill as milestones land -->
| Metric | Local (qwen3:8b) | Provider |
|---|---|---|
| Groundedness (golden set) | – | – |
| Chat p95 latency | – | – |
| Tokens saved, TOON vs JSON | – | – |
| Cache hit ratio | – | – |

## License
Apache-2.0
