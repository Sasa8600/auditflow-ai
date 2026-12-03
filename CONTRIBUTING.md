# Contributing

## Workflow
- Trunk-based: `main` is protected and always releasable.
- Branch names: `feature/<phase-or-task>` (e.g. `feature/p8-deploy`), `fix/…`, `docs/…`, `chore/…`.
- Commits: [Conventional Commits](https://www.conventionalcommits.org) — `feat(ingest): add DLQ for extraction failures`.
- Open a PR early; squash-merge when CI is green and the template checklist is done.
- One issue per change; link it in the PR (`Closes #12`).

## Local checks
Use **JDK 21** (same as CI). A newer JDK can break the Spotless palantir-java-format step.
```bash
./mvnw spotless:apply          # format
./mvnw -B verify               # unit + integration (Testcontainers, needs Docker) + coverage gate

cd web                         # UI (Node 22)
npm ci && npm run format:check && npm run test:coverage && npm run build
```

## Code standards
- Hexagonal packages: `domain` / `application` / `adapter.in|out` / `config` (enforced by ArchUnit).
- Records for DTOs/events; `@ConfigurationProperties` with validation; no field injection.
- LLM access only through Spring AI abstractions; model names only in YAML.
- Errors as `ProblemDetail`; log in JSON with `correlationId`; never log prompts containing PII.
- Coverage ≥ 80 % (JaCoCo gate). New flows need an integration test.

## Design changes
Significant decisions need an ADR in `docs/adr/` (copy `template.md`).

## Definition of Done
- [ ] Tests (unit + integration where infra is touched), coverage gate passes
- [ ] Docs updated (README / OpenAPI / ADR / diagrams)
- [ ] Metrics/logs for new flows
- [ ] CI green, PR description explains what, why, how tested
