# 0013. Golden-set evals in the app, OpenTelemetry for traces and metrics

- **Status:** Accepted
- **Date:** 2026-12-01

## Context
From P3 to P5 we added RAG, agents, guardrails and a cache. Two questions are still open: **is the model answering correctly?** and **what is the system doing in production?** A local 7–8B model changes behaviour with every prompt or model tweak, so "it looked fine when I tried it" is not enough. A switch to a hosted provider also needs numbers to compare.

## Decision
**Evals**
- A **golden set** of 13 EN/IT cases lives in `api-service/src/main/resources/evals/golden-set.json`, over three sample FatturaPA invoices in `deploy/samples/invoices`. Each case has a question, the expected agent, and the facts the answer must contain.
- Evaluation is an **application use case** (`EvaluationService`), not a test-only script. It reuses the real router and RAG pipeline, so the numbers are measured on what users get. It is triggered by `POST /api/v1/evals/run`, and the latest run is read with `GET /api/v1/evals/latest`.
- **Deterministic metrics first** (cheap, no model, stable): routing accuracy, fact recall (`FactMatcher` reads EN/IT numbers, so `1.028,00` matches `1028`), citation rate, and p50/p95 latency.
- **LLM-as-judge is optional** (`?judge=true`): Spring AI `RelevancyEvaluator` and `FactCheckingEvaluator` run at temperature 0 behind an `AnswerJudge` port. A judge error is recorded as `null`, not as a failure.
- Runs are stored in Mongo `eval_runs`, and the latest scores are exported as `auditflow.eval.score{metric}` gauges for Grafana.
- **CI:** the deterministic logic is unit-tested on every PR. The live run against Ollama is a separate workflow, `evals.yml` (manual, weekly, or the PR label `run-evals`), with score thresholds. It is **not a PR gate**: a CPU runner needs about 15 minutes and small models are noisy.

**Observability**
- **`spring-boot-starter-opentelemetry`** (Boot 4): Micrometer Observation → OTel tracer, and OTLP export of traces and metrics. Spring AI's built-in `gen_ai.*` observations (chat, embedding, vector store, tools) come for free.
- Kafka template and listener observation is enabled, so one trace covers HTTP → Kafka → worker → Kafka → api-service.
- Domain metrics come from a **`MeteredAuditTrail` decorator** on the audit port (calls, latency, tokens, PII redactions, by operation/model/outcome). The advisors are unchanged and the metric names are ours.
- Locally, `grafana/otel-lgtm` (Grafana, Tempo, Loki, Prometheus/Mimir and the OTel collector in one container) runs under the compose profile `observability`, with a provisioned "AuditFlow AI" dashboard.

## Consequences
- ➕ Every model or prompt change can be compared with one call; the numbers sit next to latency and token cost in Grafana.
- ➕ Same OTLP config for local LGTM, Azure Monitor or Grafana Cloud: only the endpoint changes.
- ➖ A synchronous `/evals/run` blocks for minutes on a local model. That is acceptable for an admin endpoint; it can move to an async job later.
- ➖ The golden set is small (13 cases). It catches regressions, not quality across the whole data distribution.

## Alternatives considered
- **Python tools (Ragas, DeepEval):** strong, but they add a second stack and run outside the app. The Spring AI evaluators cover relevancy and groundedness in Java.
- **Evals as JUnit tests only:** these can't be run against a deployed environment, and results are not kept.
- **Prometheus scrape + separate Jaeger:** more containers. OTLP push into a single LGTM image is simpler for a Mac mini.
