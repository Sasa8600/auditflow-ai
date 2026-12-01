# AuditFlow AI — Architecture

> Event-driven invoice & compliance copilot. Java 21 · Spring Boot 4 · Spring AI 2.0 · Kafka · MongoDB · PostgreSQL/pgvector · Redis · Ollama (local-first).

- **Status:** Draft v0.1 (2026-12-01)
- **Related:** [ADRs](adr/) · [Data model](data-model.md) · [Events](events.md) · [API](api.md)

---

## 1. Goals and non-goals

**Goals**
1. Ingest invoices (FatturaPA XML, PDF, photos) and compliance documents (PSD2, vendor contracts) asynchronously and reliably.
2. Extract structured invoice data, validate it, and flag compliance issues and anomalies.
3. Answer user questions with **cited** answers (hybrid RAG) and agentic tool use.
4. **Local-first:** run fully on a single Mac mini (16 GB) with Ollama; switch to a hosted provider by configuration only.
5. Production qualities: auditability, PII protection, observability, automated evaluation.

**Non-goals (v1)**
- Real payment execution or submission to SdI (Italian e-invoicing exchange).
- Multi-region deployment, HA Kafka.
- Model training (LoRA fine-tuning is an optional experiment).

## 2. Quality attributes

| Attribute | Target (v1) | How |
|---|---|---|
| Reliability | No document lost; failed docs visible | Kafka, idempotent consumers, retry + DLQ |
| Auditability | Every LLM call traceable | Audit advisor → `ai.audit.events` → Mongo (append-only) |
| Privacy | No PII sent to external providers | PII-redaction advisor, local-first default |
| Latency | Chat p95 < 8 s locally (first token < 2 s) | SSE streaming, Redis semantic cache |
| Answer quality | Groundedness ≥ 0.8 on golden set | Spring AI evaluators in CI/nightly |
| Portability | Provider/model change = config change | Code only against Spring AI abstractions |
| Observability | Tokens, latency, cache hit, cost per request | OpenTelemetry + Micrometer + Grafana |

---

## 3. System context (C4 level 1)

```mermaid
flowchart LR
    user(["👤 Finance / Compliance user"])
    admin(["👤 Admin / Auditor"])
    mcpc(["🤖 External MCP client<br/>(e.g. IDE / desktop assistant)"])

    subgraph af["AuditFlow AI"]
        sys["Invoice & Compliance Copilot"]
    end

    ollama[("Ollama<br/>local LLM + embeddings")]
    prov[("Hosted LLM provider<br/>(optional, via profile)")]
    idp[("Keycloak<br/>OAuth2 / OIDC")]

    user -- "upload docs, ask questions" --> sys
    admin -- "review audit trail, evals" --> sys
    mcpc -- "MCP tools" --> sys
    sys -- "chat, embeddings, vision" --> ollama
    sys -. "only with 'provider' profile" .-> prov
    sys -- "authenticate users" --> idp
```

---

## 4. Containers (C4 level 2)

```mermaid
flowchart LR
    ui["<b>web</b><br/>Angular 22 (zoneless, signals) + nginx<br/>upload · chat · citations · evals"]
    kc["<b>Keycloak</b><br/>OIDC"]

    subgraph app["Spring Boot 4 services"]
        direction TB
        api["<b>api-service</b><br/>REST + SSE · ChatClient<br/>Agents · Advisors · MCP server"]
        worker["<b>ingest-worker</b><br/>extraction · chunking<br/>embedding"]
    end

    kafka{{"<b>Kafka</b> (KRaft)<br/>doc.ingested · doc.extracted<br/>doc.chunked · doc.failed<br/>ai.audit.events"}}

    subgraph data["Data stores"]
        direction TB
        mongo[("<b>MongoDB</b><br/>documents · invoices<br/>chat memory · audit log")]
        pg[("<b>PostgreSQL + pgvector</b><br/>chunks · embeddings · FTS")]
        redis[("<b>Redis</b><br/>semantic cache")]
    end

    ollama[("<b>Ollama</b><br/>127.0.0.1:11434")]
    otel["<b>OTel</b> → Prometheus → Grafana"]

    ui -- "HTTPS / SSE" --> api
    ui -- "login" --> kc
    api -- "publish" --> kafka
    kafka -- "consume" --> worker
    worker -- "publish next step / DLQ" --> kafka
    api --> mongo & pg & redis
    worker --> mongo & pg
    api -- "chat, tools" --> ollama
    worker -- "extract, embed" --> ollama
    app -. "traces, metrics" .-> otel
```

| Container | Responsibility | Scales by |
|---|---|---|
| `api-service` | Sync user traffic: upload, chat (SSE), agents, MCP server, audit publishing | Replicas (stateless) |
| `ingest-worker` | Async pipeline: parse → extract → validate → chunk → embed | Kafka partitions / consumer instances |
| `web` | Angular SPA (EN/IT) served by nginx, which proxies `/api` (same origin, SSE unbuffered) | Replicas (static) |

---

## 5. Components of `api-service` (C4 level 3)

```mermaid
flowchart TB
    subgraph in["adapter/in"]
        docCtl["DocumentController<br/>POST /documents"]
        chatCtl["ChatController<br/>POST /chat (SSE)"]
        mcpSrv["MCP Server<br/>(@McpTool)"]
    end

    subgraph appl["application"]
        router["AgentRouter<br/>(routing pattern)"]
        validator["InvoiceValidatorAgent"]
        compliance["ComplianceCheckerAgent"]
        analyst["SpendAnalystAgent<br/>(typed read-only tools, ADR 0010)"]
        tools["Tools (@Tool)<br/>findInvoices · monthlySummary<br/>searchDocs · checkVat"]
    end

    subgraph chain["ChatClient advisor chain (order, ADR 0011)"]
        a1["1 AuditAdvisor"]
        a2["2 SafeGuardAdvisor"]
        a3["3 MessageChatMemoryAdvisor"]
        a4["4 RetrievalAugmentationAdvisor<br/>(hybrid search + RRF)"]
        a5["5 PiiRedactionAdvisor"]
    end

    subgraph out["adapter/out"]
        mongoRepo["Mongo repositories"]
        vs["PgVectorStore + FTS"]
        cache["Redis answer cache<br/>(ADR 0012, used by /ask)"]
        kafkaPub["Kafka publisher"]
        llm["ChatModel / EmbeddingModel<br/>(Ollama | provider)"]
    end

    docCtl --> mongoRepo & kafkaPub
    chatCtl --> router
    mcpSrv --> tools
    router --> validator & compliance & analyst
    validator & compliance & analyst --> tools
    router --> a1 --> a2 --> a3 --> a4 --> a5 --> llm
    a1 --> kafkaPub
    a3 --> mongoRepo
    a4 --> vs
    askSvc["QuestionAnsweringService (/ask)"] --> cache
    askSvc --> a1
    tools --> mongoRepo & vs
```

Package layout (hexagonal):
```
com.auditflow.api
├─ domain/            # Invoice, Document, ComplianceFinding (no Spring imports)
├─ application/       # agents, use cases, ports (interfaces)
├─ adapter/in/web     # controllers, SSE
├─ adapter/in/mcp     # MCP tools
├─ adapter/out/mongo | kafka | vector | cache | llm
└─ config/            # ChatClient beans, advisors, properties
```
ArchUnit enforces: `domain` → nothing; `application` → `domain` only; adapters → application/domain.

---

## 6. Key flows

### 6.1 Document ingestion (async, event-driven)

```mermaid
sequenceDiagram
    autonumber
    actor U as User
    participant API as api-service
    participant M as MongoDB
    participant K as Kafka
    participant W as ingest-worker
    participant O as Ollama
    participant P as Postgres/pgvector

    U->>API: POST /documents (file, Idempotency-Key)
    API->>M: insert document {status: RECEIVED, sha256}
    API->>K: doc.ingested v1 (documentId)
    API-->>U: 202 Accepted {documentId}
    K->>W: doc.ingested
    W->>M: already processed? (idempotency by documentId+step)
    alt FatturaPA XML
        W->>W: parse XML → Invoice (no LLM)
    else PDF / image
        W->>O: structured output (+ vision for images) → Invoice
    end
    W->>W: Bean Validation + business rules
    W->>M: save invoice, status EXTRACTED
    W->>K: doc.extracted v1
    W->>W: chunk (TokenTextSplitter)
    W->>O: embed chunks
    W->>P: upsert chunks + vectors
    W->>M: status INDEXED
    W->>K: doc.chunked v1
    Note over W,K: On error: retry with backoff (3x) → doc.failed (DLQ), status FAILED
    U->>API: GET /documents/{id} (or SSE status)
```

### 6.2 Chat with RAG and agents

```mermaid
sequenceDiagram
    autonumber
    actor U as User
    participant API as ChatController
    participant R as AgentRouter
    participant ADV as Advisor chain
    participant C as Redis answer cache
    participant V as Hybrid search (pgvector + FTS)
    participant T as Tools
    participant O as Ollama
    participant K as Kafka

    U->>API: POST /chat {conversationId, message} (SSE)
    API->>R: route(message)
    R->>O: classify intent (structured output)
    R->>ADV: prompt for chosen agent
    ADV->>ADV: audit start · SafeGuard (refuse injection phrases)
    ADV->>ADV: load chat memory (Mongo)
    ADV->>V: retrieve top-k chunks (vector + FTS, RRF)
    ADV->>ADV: redact PII (hosted provider only)
    ADV->>O: prompt + context + tool schemas
    loop tool calls
        O-->>T: call find_invoices / monthly_spend_summary / check_vat
        T-->>O: results (TOON)
    end
    O-->>U: streamed answer + citations
    Note over C: /ask only: semantic answer cache before RAG (ADR 0012)
    ADV->>K: ai.audit.events (prompt hash, model, tokens, latency, citations)
```

### 6.3 Provider switch (configuration only)

```mermaid
flowchart LR
    yml["application.yml<br/>spring.ai.model.chat=ollama"] --> bean{"ChatModel bean"}
    prof["application-provider.yml<br/>spring.ai.model.chat=openai"] --> bean
    bean -->|default| ol["OllamaChatModel"]
    bean -->|profile 'provider'| oa["OpenAiChatModel"]
    code["Application code<br/>(ChatClient only)"] --> bean
```

---

## 7. Deployment

### 7.1 Local (Mac mini, Docker Compose) — default
```mermaid
flowchart TB
    subgraph mac["Mac mini 16 GB (macOS)"]
        oll["Ollama (native, Metal GPU)<br/>127.0.0.1:11434 ~6 GB"]
        subgraph dc["Docker Compose (OrbStack)"]
            k["kafka 512 MB"]
            mg["mongodb 512 MB"]
            pgc["postgres+pgvector 512 MB"]
            rd["redis 128 MB"]
            apic["api-service 768 MB"]
            wk["ingest-worker 768 MB"]
            obs["otel + prometheus + grafana (on demand)"]
            kcl["keycloak (on demand)"]
        end
    end
    mb["MacBook<br/>SSH / Tailscale"] -->|ssh, :4200, :8080 via tunnel| mac
    apic --> oll
    wk --> oll
```
Ollama runs **natively** (not in Docker) to use the Apple GPU. Containers reach it via `host.docker.internal:11434`; the port is never published to the network.

### 7.2 Kubernetes (demo / cloud)
```mermaid
flowchart LR
    user["Browser / MCP client"] --> ing["Ingress (nginx)<br/>/ → web · /api, /mcp → api-service"]
    ing --> web["web (nginx + SPA) ×2"]
    ing --> api["api-service ×2–6 (HPA, PDB)"]
    api -->|Kafka| wk["ingest-worker ×1–3"]
    api & wk --> pvc[("uploads PVC (RWX)")]
    api & wk --> pg[("PostgreSQL + pgvector<br/>Flexible Server / RDS")]
    api & wk --> infra["Kafka · MongoDB · Redis Stack<br/>(in-cluster for the demo)"]
    api & wk --> llm["Hosted model (provider profile)<br/>or host Ollama on kind"]
    kc["Keycloak"] -. JWT .-> api
```
- One Helm chart (`deploy/helm/auditflow`) for the three workloads; `values-kind.yaml` + `deploy/kind` for local, `scripts/kind-up.sh` does it all (ADR 0016).
- Terraform for Azure (AKS, ACR, Flexible Server, Key Vault) and AWS (VPC, EKS, ECR, RDS) in `infra/terraform`, EU regions by default.
- Release: tag `vX.Y.Z` → GHCR images with SBOM + provenance, chart as OCI artifact, GitHub release.

---

## 8. Cross-cutting concerns

| Concern | Approach |
|---|---|
| **Security** | OAuth2 resource server (Keycloak JWT) behind `auditflow.security.enabled`; roles `USER`, `AUDITOR`, `ADMIN`; tenant only from the `tenant_id` claim when authenticated (ADR 0015). Locally off, ports on 127.0.0.1. Pods non-root, seccomp, dropped capabilities, optional NetworkPolicies |
| **PII / GDPR** | Redaction advisor (IBAN, card, personal codice fiscale, email, phone; partita IVA kept) last in the advisor chain, on by default for hosted models (ADR 0011); `SafeGuardAdvisor` for injection phrases; audit trail with prompt hashes only, 30-day TTL; conversation delete endpoint |
| **Resilience** | Resilience4j around LLM calls: timeout, retry, circuit breaker; fallback to smaller model (`qwen3:4b`) |
| **Idempotency** | `Idempotency-Key` header on upload; consumers dedupe by `(documentId, step)` |
| **Observability** | `spring-boot-starter-opentelemetry`: OTLP traces across HTTP → Kafka → worker (Kafka observation on); Spring AI `gen_ai.*` observations; `auditflow.ai.calls/latency/tokens/pii.redactions` from `MeteredAuditTrail`; Grafana LGTM + dashboard locally (ADR 0013) |
| **Evaluation** | 13-case EN/IT golden set; deterministic routing / fact recall / citation / latency + optional `RelevancyEvaluator` / `FactCheckingEvaluator`; runs in Mongo `eval_runs`, gauges `auditflow.eval.score`; live run in `evals.yml` (ADR 0013) |
| **Token efficiency** | TOON encoding for tabular context and tool results; JSON for structured output and tool arguments |
| **Config** | Profiles `local` (default), `provider`, `test`; secrets via env / `.env` (never committed) |

## 9. Risks

| Risk | Mitigation |
|---|---|
| 16 GB RAM pressure | Memory limits, on-demand observability stack, smaller fallback model |
| Local model quality for extraction | Deterministic FatturaPA XML parser first; LLM only for PDFs/images; validation + eval set |
| Hallucinated answers | Citations mandatory, groundedness evals, "I don't know" prompt policy |
| Text-to-Mongo injection | Avoided: typed read-only tools with bounded parameters instead of model-written queries (ADR 0010) |
