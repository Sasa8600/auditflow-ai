# AuditFlow AI — Architecture

> Event-driven invoice & compliance copilot. Java 21 · Spring Boot 4 · Spring AI 2.0 · Kafka · MongoDB · PostgreSQL/pgvector · Redis · Ollama (local-first).

- **Status:** v1.0, P1–P8 implemented (updated 2026-12-03)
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
| Answer quality | Groundedness ≥ 0.8 on golden set | Spring AI evaluators in the `evals.yml` workflow (weekly + on demand) |
| Portability | Provider/model change = config change | Code only against Spring AI abstractions |
| Observability | Tokens, latency, cache hit per request | OpenTelemetry (OTLP) + Micrometer + Grafana LGTM |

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
    otel["<b>Grafana LGTM</b><br/>OTLP: traces · metrics · logs"]

    ui -- "HTTPS / SSE" --> api
    ui -. "login (planned)" .-> kc
    kc -. "JWT" .-> api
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
| `api-service` | Sync user traffic: upload, search/ask, chat (SSE), agents, MCP server, evals; publishes and consumes audit events, invalidates the answer cache on `doc.chunked` | Replicas (stateless) |
| `ingest-worker` | Async pipeline: parse → extract → validate → chunk → embed | Kafka partitions / consumer instances |
| `web` | Angular SPA (EN/IT) served by nginx, which proxies `/api` (same origin, SSE unbuffered) | Replicas (static) |

---

## 5. Components of `api-service` (C4 level 3)

```mermaid
flowchart TB
    subgraph in["adapter/in"]
        docCtl["DocumentController<br/>POST /documents"]
        chatCtl["ChatController<br/>POST /chat (SSE)"]
        askCtl["AskController<br/>POST /ask"]
        mcpSrv["MCP Server<br/>(@McpTool, @McpPrompt)"]
        kin["Kafka listeners<br/>ai.audit.events · doc.chunked"]
    end

    subgraph appl["application"]
        router["ChatService router<br/>LLM intent classifier,<br/>KeywordRouter fallback"]
        docqa["DOCUMENT_QA agent<br/>(RAG, no tools)"]
        validator["INVOICE_VALIDATOR agent"]
        compliance["COMPLIANCE_CHECKER agent"]
        analyst["SPEND_ANALYST agent"]
        tools["Typed read-only @Tools (ADR 0010)<br/>find_invoices · invoice_findings<br/>monthly_spend_summary · top_suppliers<br/>check_vat · search_documents"]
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
    router --> docqa & validator & compliance & analyst
    validator & compliance & analyst --> tools
    router --> a1 --> a2 --> a3 --> a4 --> a5 --> llm
    a1 --> kafkaPub
    a3 --> mongoRepo
    a4 --> vs
    askCtl --> askSvc["QuestionAnsweringService (/ask)"]
    askSvc --> cache
    askSvc --> a1
    kin --> mongoRepo & cache
    tools --> mongoRepo & vs
```

Package layout (hexagonal):
```
com.auditflow.api
├─ domain/            # Invoice, Document, ComplianceFinding (no Spring imports)
├─ application/       # agents, use cases, ports (interfaces)
├─ adapter/in/web     # controllers, SSE
├─ adapter/in/mcp     # MCP tools + prompts
├─ adapter/in/kafka   # audit sink, cache invalidation
├─ adapter/out/mongo | kafka | vector (+ vector/cache) | llm | eval | metrics | storage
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
    W->>W: verify sha256, status VALIDATED
    alt FatturaPA XML
        W->>W: parse XML → Invoice (no LLM)
    else PDF / image
        W->>O: structured output (+ vision for images) → Invoice
    end
    W->>W: InvoiceValidator: totals, VAT rates, P.IVA / CF → findings
    W->>M: save invoice + compliance_findings, status EXTRACTED
    W->>K: doc.extracted v1
    K->>W: doc.extracted (group ingest-worker-indexer)
    W->>W: render invoice text + PDF text, chunk (TokenTextSplitter)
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
    R->>O: classify intent (structured output, KeywordRouter if it fails)
    R->>ADV: prompt for chosen agent
    ADV->>ADV: audit start · SafeGuard (refuse injection phrases)
    ADV->>ADV: load chat memory (Mongo)
    ADV->>V: retrieve top-k chunks (vector + FTS, RRF)
    ADV->>ADV: redact PII (hosted provider only)
    ADV->>O: prompt + context + tool schemas
    loop tool calls
        O-->>T: call find_invoices / monthly_spend_summary / check_vat …
        T-->>O: results (TOON)
    end
    O-->>U: streamed answer + citations (SSE meta · tool · token · final)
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
        subgraph jvm["JVMs on the host (./mvnw spring-boot:run)"]
            apic["api-service :8080"]
            wk["ingest-worker :8081"]
        end
        subgraph dc["Docker Compose (OrbStack), ports on 127.0.0.1"]
            k["kafka 1 GB"]
            mg["mongodb 1 GB"]
            pgc["postgres+pgvector 512 MB"]
            rd["redis-stack 192 MB"]
            obs["lgtm 1 GB (profile observability)"]
            webc["web / nginx 128 MB (profile ui)"]
            kcl["keycloak 768 MB (profile auth)"]
            kui["kafka-ui 384 MB (profile tools)"]
        end
    end
    mb["MacBook<br/>SSH / Tailscale"] -->|ssh, :4200, :8080 via tunnel| mac
    apic --> oll
    wk --> oll
    jvm -- "Kafka, Mongo, Postgres, Redis" --> dc
```
Ollama runs **natively** (not in Docker) to use the Apple GPU; the port is never published to the network. The two Spring Boot services run on the host during development; their image (`deploy/docker/Dockerfile`) is built for kind, Helm and the release workflow.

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
| **Security** | OAuth2 resource server (Keycloak JWT) behind `auditflow.security.enabled`; roles `USER`, `AUDITOR`, `ADMIN`; tenant only from the `tenant_id` claim when authenticated (ADR 0015); CSRF on except for bearer-token requests. Locally off, ports on 127.0.0.1. The UI has no OIDC login yet. Pods non-root, seccomp, dropped capabilities, optional NetworkPolicies |
| **PII / GDPR** | Redaction advisor (IBAN, card, personal codice fiscale, email, phone; partita IVA kept) last in the advisor chain, on by default for hosted models (ADR 0011); `SafeGuardAdvisor` for injection phrases; audit trail with prompt hashes only, 30-day TTL; conversation delete endpoint (tenant export/erase endpoints are planned) |
| **Resilience** | Spring AI retry on model calls (2 attempts, exponential backoff); router falls back to deterministic `KeywordRouter` when the LLM classifier fails; agent failures end the SSE stream with an `error` event; Kafka retries (1 s, 4 s, 16 s) then DLQ. Low RAM: smaller model by config (`OLLAMA_CHAT_MODEL=qwen3:4b`). No circuit breaker yet |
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
