# 0004. Hexagonal architecture in a Maven multi-module repo

- **Status:** Accepted
- **Date:** 2026-12-01

## Context
LLM providers, stores and transports will change during the project. Domain logic (invoice validation, compliance rules) must stay testable without infrastructure.

## Decision
- Monorepo, Maven multi-module: `common`, `api-service`, `ingest-worker`, `ui`, `deploy`.
- Inside each service: `domain` → `application` (use cases, ports) → `adapter/in|out` → `config`.
- Rules enforced by **ArchUnit** tests; Spotless + Checkstyle in CI.

## Alternatives considered
- **Layered (controller/service/repository):** familiar, but leaks infra into logic.
- **Polyrepo:** heavier for a single-developer project.

## Consequences
- ➕ Swappable adapters (Ollama ↔ provider, pgvector ↔ other store), fast unit tests.
- ➖ More packages/boilerplate (mappers).
