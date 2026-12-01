package com.auditflow.api.adapter.out.vector.cache;

import com.auditflow.api.application.port.out.AnswerCache;
import com.auditflow.api.domain.search.GroundedAnswer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import redis.clients.jedis.RedisClient;
import redis.clients.jedis.params.SetParams;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@link AnswerCache} on Spring AI's {@code RedisVectorStore}. The question is embedded and stored
 * with a {@code scope} tag = hash(tenant, data version); the answer JSON lives under its own key
 * with the same TTL. Lookup = vector search filtered by scope with a high similarity threshold.
 *
 * <p>Invalidation is O(1): {@code doc.chunked} bumps the tenant's data version, so the scope
 * changes and old entries are simply never matched again (they expire by TTL).
 */
class RedisSemanticAnswerCache implements AnswerCache {

    static final String VECTOR_PREFIX = "auditflow:answer-cache:";
    static final String ANSWER_PREFIX = "auditflow:answer:";
    static final String VERSION_PREFIX = "auditflow:data-version:";
    static final String SCOPE = "scope";

    private static final Logger log = LoggerFactory.getLogger(RedisSemanticAnswerCache.class);

    private final VectorStore store;
    private final RedisClient redis;
    private final JsonMapper json;
    private final AnswerCacheProperties properties;

    RedisSemanticAnswerCache(VectorStore store, RedisClient redis, JsonMapper json, AnswerCacheProperties properties) {
        this.store = store;
        this.redis = redis;
        this.json = json;
        this.properties = properties;
    }

    @Override
    public Optional<GroundedAnswer> lookup(String tenantId, String question) {
        try {
            List<Document> hits = store.similaritySearch(SearchRequest.builder()
                    .query(question)
                    .topK(1)
                    .similarityThreshold(properties.similarityThreshold())
                    .filterExpression(SCOPE + " == '" + scope(tenantId) + "'")
                    .build());
            if (hits.isEmpty()) {
                return Optional.empty();
            }
            String answer = redis.get(ANSWER_PREFIX + hits.getFirst().getId());
            return answer == null ? Optional.empty() : Optional.of(json.readValue(answer, GroundedAnswer.class));
        } catch (RuntimeException e) {
            log.warn("Answer cache lookup failed, treating as miss: {}", e.getMessage());
            return Optional.empty();
        }
    }

    @Override
    public void store(String tenantId, String question, GroundedAnswer answer) {
        try {
            String id = UUID.randomUUID().toString();
            long ttlMs = properties.ttl().toMillis();
            redis.set(
                    ANSWER_PREFIX + id,
                    json.writeValueAsString(answer),
                    SetParams.setParams().px(ttlMs));
            store.add(List.of(Document.builder()
                    .id(id)
                    .text(question)
                    .metadata(Map.of(SCOPE, scope(tenantId)))
                    .build()));
            redis.pexpire(VECTOR_PREFIX + id, ttlMs);
        } catch (RuntimeException e) {
            log.warn("Answer cache store failed: {}", e.getMessage());
        }
    }

    @Override
    public void invalidate(String tenantId) {
        try {
            redis.incr(VERSION_PREFIX + tenantId);
        } catch (RuntimeException e) {
            log.warn("Answer cache invalidation failed for tenant {}: {}", tenantId, e.getMessage());
        }
    }

    /** Tag-safe (hex only) scope of the tenant's current data version. */
    String scope(String tenantId) {
        String version = redis.get(VERSION_PREFIX + tenantId);
        return sha256(tenantId + "|" + (version == null ? "0" : version)).substring(0, 32);
    }

    private static String sha256(String text) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
