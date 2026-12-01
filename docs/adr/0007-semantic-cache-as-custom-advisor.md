# 0007. Semantic cache as a custom ChatClient advisor

- **Status:** Superseded by [0012](0012-semantic-answer-cache-behind-a-port.md)
- **Date:** 2026-12-01

## Context
Users repeat similar questions ("total spend in March?"). Local inference is slow; provider calls cost money. Spring AI has no built-in semantic cache.

## Decision
- Implement `SemanticCacheAdvisor` (Spring AI `CallAdvisor` + `StreamAdvisor`).
- Key = embedding of the redacted user question + tenant + agent + data version; stored in **Redis** (vector similarity, threshold configurable, default 0.95), TTL 24 h.
- Invalidate by bumping the tenant's data version when new documents are indexed.
- Placed after PII redaction, before memory/RAG in the advisor chain.

## Alternatives considered
- **Exact-match cache:** misses paraphrases.
- **No cache:** simpler, slower, costlier.

## Consequences
- ➕ Lower latency/cost; demonstrates custom advisor development; cache hit ratio metric.
- ➖ Risk of stale/wrong hits → conservative threshold, data-version invalidation, `X-Cache` header for transparency.
