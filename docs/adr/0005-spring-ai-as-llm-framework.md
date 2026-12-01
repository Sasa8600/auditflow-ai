# 0005. Spring AI 2.0 as the LLM framework

- **Status:** Accepted
- **Date:** 2026-12-01

## Context
Backend is Java/Spring. We need chat, embeddings, structured output, tool calling, advisors, memory, vector stores, MCP, evaluation and observability with provider portability.

## Decision
Use **Spring AI 2.0.x** (GA June 2026) on **Spring Boot 4.0.x**, Java 21. Use its abstractions everywhere; custom behaviour via `Advisor` implementations.

## Alternatives considered
- **LangChain4j:** mature, framework-agnostic; less native Spring Boot auto-config/observability integration.
- **Direct HTTP clients:** full control, no portability, much more code.

## Consequences
- ➕ Auto-configuration, Micrometer observability, MCP starters, portable options.
- ➖ Tied to Spring AI release cadence; breaking changes between majors (mitigated by BOM pinning + Dependabot).
