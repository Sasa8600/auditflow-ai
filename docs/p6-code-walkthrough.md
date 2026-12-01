# P6 code walkthrough: evals and observability

Phase 6 answers two questions: **"Is the model answering correctly?"** (evals) and **"What is the system doing right now?"** (traces + metrics). The code is in `api-service`; both services gain the OTel starter.

## 1. The big picture

```
POST /api/v1/evals/run?judge=true
  └─ EvaluationService
       for each case in golden-set.json (13 EN/IT)
         ├─ IntentClassifier.route(q)          → routedCorrectly?
         ├─ (answered cases) AskQuestionUseCase → GroundedAnswer
         │     ├─ FactMatcher.contains(answer, expectedFacts) → factRecall
         │     ├─ any citation cited?                         → cited
         │     └─ AnswerJudge (optional)  → RelevancyEvaluator, FactCheckingEvaluator
         └─ latency
       EvalScores.of(results)  → routing, recall, citation, relevancy, groundedness, p50/p95
       EvalRunStore.save(run)  → Mongo eval_runs + gauges auditflow.eval.score{metric}

HTTP ─▶ api-service ─▶ Kafka ─▶ ingest-worker ─▶ Kafka ─▶ api-service      (one trace, W3C traceparent in headers)
  Micrometer Observation ─▶ OTel bridge ─▶ OTLP http://localhost:4318 ─▶ grafana/otel-lgtm
  ChatClient / EmbeddingModel / VectorStore / @Tool  ─▶ gen_ai.* observations (Spring AI built-in)
  AuditTrail ─▶ MeteredAuditTrail (decorator) ─▶ auditflow.ai.calls / latency / tokens / pii.redactions
```

## 2. Classes by layer

| Layer | Class | Role |
|---|---|---|
| domain.eval | `EvalCase` | Question, expected agent, `answered` flag, expected facts |
| domain.eval | `EvalCaseResult`, `EvalRun` | Per-case metrics (nullable when not applicable) and one run |
| domain.eval | `EvalScores` | Aggregates; nearest-rank p50/p95 over answered cases |
| domain.eval | `FactMatcher` | Case-insensitive fact check that reads `1.028,00`, `1,028.00` and `1028` as the same number |
| port in | `EvaluateUseCase` | `run(tenant, judge)`, `latest(tenant)` |
| port out | `GoldenSet`, `AnswerJudge`, `EvalRunStore` | Where cases come from, who judges, where runs go |
| application | `EvaluationService` | The loop above; one failing case is recorded, never aborts the run |
| adapter.out.eval | `ClasspathGoldenSet` | Reads `auditflow.evals.golden-set` (Jackson 3) once |
| adapter.out.llm | `SpringAiAnswerJudge` | Spring AI evaluators on a cloned builder with temperature 0; context = top 5 hybrid hits |
| adapter.out.mongo | `MongoEvalRunStore` | `eval_runs` collection + `auditflow.eval.score` gauges |
| adapter.out.metrics | `MeteredAuditTrail` | `@Primary` decorator around `KafkaAuditTrail`: counters, timer, token and redaction summaries |
| adapter.in.web | `EvalController` | `POST /evals/run`, `GET /evals/latest` |
| deploy | `grafana/dashboards/auditflow-ai.json` | Calls/s, latency p95, tokens, PII redactions, cache hits, eval scores, Kafka |
| CI | `.github/workflows/evals.yml`, `scripts/run-evals.sh` | Live run on Ollama, thresholds, results as an artifact |

## 3. Walking through one eval case

`vat-0042-it`: "Quanto è l'IVA totale della fattura 2026/0042?", expected `DOCUMENT_QA`, fact `178`.

1. `route()` calls the same router as `/chat` (keyword first, then LLM). If it returns `DOCUMENT_QA`, `routedCorrectly = true`.
2. `rag.answer()` is the real `/ask` path, so the semantic cache, guardrails and audit advisors all apply (an eval run shows up in `/audit` too).
3. The model answers "L'IVA totale è 178,00 EUR [1]." `FactMatcher` normalises `178,00` to `178`, so the fact is found and `factRecall = 1.0`. Citation `[1]` is used, so `cited = true`.
4. With `judge=true`, `RelevancyEvaluator` asks "does the answer address the question, given the context?" and `FactCheckingEvaluator` asks "is the claim supported by the context?" (Bespoke-MiniCheck style). Each returns `EvaluationResponse.isPass()`.
5. Routing-only cases (`answered: false`, e.g. "Quanto abbiamo speso per mese…") only count toward routing accuracy. Their answers come from tools, not RAG.

## 4. Patterns

- **Decorator:** `MeteredAuditTrail` adds metrics without touching the advisors or the Kafka adapter. It is selected by `@Primary`; the real adapter is injected with `@Qualifier("kafkaAuditTrail")`.
- **Ports for every external thing:** golden set, judge and store are ports, so `EvaluationServiceTest` runs with fakes in milliseconds.
- **Null means "not measured":** `Double`/`Boolean` instead of primitives, so "judge disabled" or "judge failed" is not counted as a 0.
- **Deterministic before probabilistic:** cheap string and number checks run on every run, and LLM-as-judge only on request.
- **Fail soft:** an exception in one case becomes `error` on that case; a judge error becomes `null`.

## 5. Spring AI and Spring Boot features used

| Feature | Where |
|---|---|
| `RelevancyEvaluator`, `FactCheckingEvaluator`, `EvaluationRequest/Response` | `SpringAiAnswerJudge` |
| `ChatClient.Builder.clone()` + `defaultOptions(temperature 0)` | Judge isolated from the app's default options |
| Spring AI observations (`gen_ai.client.operation`, `gen_ai.client.token.usage`, vector store, tool calls) | Automatic once a tracer and meter registry exist |
| `spring-boot-starter-opentelemetry` (Boot 4) | OTLP traces + metrics, `management.opentelemetry.*` |
| `spring.kafka.template/listener.observation-enabled` | Trace context across Kafka |
| Micrometer `Counter`, `Timer`, `DistributionSummary`, `Gauge` | `MeteredAuditTrail`, `MongoEvalRunStore` |

## 6. Configuration

```yaml
auditflow.evals.golden-set: classpath:evals/golden-set.json
management:
  tracing.sampling.probability: ${TRACING_SAMPLING:1.0}
  opentelemetry.tracing.export.otlp.endpoint: ${OTEL_EXPORTER_OTLP_ENDPOINT:http://localhost:4318}/v1/traces
  otlp.metrics.export.url: ${OTEL_EXPORTER_OTLP_ENDPOINT:http://localhost:4318}/v1/metrics
```
Test profiles turn OTLP export off. Start LGTM with `docker compose -f deploy/docker-compose.yml --profile observability up -d lgtm`, then open Grafana on `http://localhost:3000`, dashboard "AuditFlow AI".

## 7. Tests

| Test | What it proves |
|---|---|
| `FactMatcherTest` | EN/IT numbers, dates, case-insensitive words |
| `EvalScoresTest` | Rates ignore `null`, nearest-rank percentiles |
| `EvaluationServiceTest` | Routing-only cases, judge on/off, one failing case doesn't stop the run, run is saved |
| `ClasspathGoldenSetTest` | Bundled file parses; every answered case has facts |
| `SpringAiAnswerJudgeTest` | Evaluators get the question, the retrieved context and the answer; a judge error becomes `null` |
| `EvalControllerTest` | `judge` parameter, `404` when no run yet |
| `MeteredAuditTrailTest` | Metric names, tags and values; delegates to the real trail |
| `EvalRunStoreIntegrationTest` | Real Mongo: records with nullable fields round-trip; latest per tenant |

## 8. Interview Q&A

**Q1. How do you evaluate a RAG system without a data-science team?**
I start with a small golden set built from real documents, with expected facts and the expected route. Cheap deterministic metrics run first: fact recall, citation rate, routing accuracy and latency percentiles. LLM-as-judge (Spring AI `RelevancyEvaluator` and `FactCheckingEvaluator`) is added for relevancy and groundedness, at temperature 0, and treated as a signal, not as truth.

**Q2. Why not make the live eval a PR gate?**
A 7–8B model on a CPU runner takes about 15 minutes and is noisy, so a gate would be slow and flaky. The logic (matchers, scoring, wiring) is unit-tested on every PR. The live run is a separate workflow (manual, weekly, or the `run-evals` label) with thresholds, and its results are uploaded as an artifact.

**Q3. What does `FactCheckingEvaluator` actually check?**
It sends the context documents and the answer to a judge model, which decides whether the claim is supported by the context. That is groundedness, i.e. no hallucination. `RelevancyEvaluator` checks something different: whether the answer addresses the question. An answer can be grounded but irrelevant, or relevant but made up.

**Q4. How do you trace a request across Kafka?**
Micrometer Observation is bridged to OpenTelemetry by the Boot 4 starter. With `observation-enabled` on the `KafkaTemplate` and the listener container, the `traceparent` header is written on send and continued on receive. So upload → `doc.ingested` → worker → `doc.extracted` → api-service shows up as a single trace in Tempo.

**Q5. Why a decorator for metrics instead of putting them in the advisor?**
The advisor's job is to build an `AuditRecord`. Every model call already produces one, with tokens, latency, model and outcome. Decorating the `AuditTrail` port turns the same record into metrics in one place, keeps the advisor single-purpose, and keeps metric names under our control. Spring AI's own `gen_ai.*` metrics still exist alongside.

**Q6. Which metrics would you alert on in production?**
- p95 of `auditflow.ai.latency` by operation
- the error and blocked rate from `auditflow.ai.calls{outcome}`
- token rate (cost)
- the DLQ (`doc.failed`) rate
- a drop in `auditflow.eval.score{metric="groundedness_rate"}` after a model or prompt change
