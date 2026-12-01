# 0012. Semantic answer cache behind an application port (supersedes 0007)

- **Status:** Accepted
- **Date:** 2026-12-01

## Context
ADR 0007 planned a custom `SemanticCacheAdvisor`. Spring AI 2.0 now ships one (`spring-ai-redis-semantic-cache`). While building P5 we found two problems with caching at the advisor level for `/ask`:
1. A cached `ChatResponse` loses the RAG document context, so a hit would come back **without citations**. Citations are the point of `/ask`.
2. If the cache advisor sits after RAG, the cache key becomes the augmented prompt, which is dominated by the retrieved chunks. Similarity then means "similar context", not "same question".

## Decision
- An `AnswerCache` port in the application layer. `QuestionAnsweringService` does lookup → (miss) RAG → store, and caches **only grounded answers** (at least one citation). A refusal may become answerable after the next upload.
- The adapter is `RedisSemanticAnswerCache` on Spring AI's **`RedisVectorStore`** (Redis Stack / RediSearch):
  - The question embedding is stored with a `scope` TAG = `sha256(tenant | dataVersion)`.
  - The full `GroundedAnswer` JSON (with citations) lives under its own key, with the same TTL (24 h).
  - Lookup = top-1 vector search filtered by scope, cosine similarity ≥ **0.95**.
- **Invalidation in O(1):** `doc.chunked` bumps `auditflow:data-version:{tenant}`. The scope changes, so old entries are never matched again and expire by TTL.
- The store is **built by hand**, not with the Redis vector-store starter. A second auto-configured `VectorStore` bean would compete with the pgvector one.
- Jedis is pinned to 7.4.1, because Boot 4.0 manages 7.0, which lacks `RedisClient`.
- **Fail open:** every Redis error is logged and treated as a miss. The cache is never on the critical path.
- The answer carries `cacheHit`. Hits are audited with `cacheHit=true`.
- Chat (`/chat`) is **not** cached: answers depend on conversation memory and tools.

## Alternatives considered
- **Spring AI `SemanticCacheAdvisor`:** less code and a nice showcase, but it drops citations (see Context). It remains a good fit for plain, non-RAG prompts.
- **Exact-match cache (hash of the normalised question):** no false hits, but it misses paraphrases like "IVA della 2026/0042?" vs "Quanto è l'IVA della fattura 2026/0042?".
- **Cache in pgvector:** one store fewer, but no TTL and it mixes hot cache writes with the document index.

## Consequences
- ➕ Repeated questions return in milliseconds with the same citations; tenants are isolated by scope; a new document invalidates instantly.
- ➖ Redis Stack (not plain Redis) is required. The compose file now uses `redis/redis-stack-server`.
- ➖ A threshold that is too low gives wrong answers for different invoice numbers. 0.95 is conservative; P6 evals will tune it.
- ➖ Every lookup costs one embedding call, even on a miss.
