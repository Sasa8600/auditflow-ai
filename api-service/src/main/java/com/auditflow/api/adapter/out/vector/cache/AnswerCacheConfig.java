package com.auditflow.api.adapter.out.vector.cache;

import com.auditflow.api.application.port.out.AnswerCache;
import org.slf4j.LoggerFactory;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.redis.RedisVectorStore;
import org.springframework.ai.vectorstore.redis.RedisVectorStore.MetadataField;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import redis.clients.jedis.RedisClient;
import tools.jackson.databind.json.JsonMapper;

/**
 * Builds the Redis vector store by hand (no Spring AI Redis starter): an auto-configured second
 * {@code VectorStore} bean would compete with the pgvector one used for document retrieval.
 */
@Configuration(proxyBeanMethods = false)
class AnswerCacheConfig {

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(name = "auditflow.cache.enabled", havingValue = "true")
    static class Redis {

        @Bean(destroyMethod = "close")
        RedisClient answerCacheRedis(AnswerCacheProperties properties) {
            return RedisClient.create(properties.redisUri());
        }

        @Bean
        AnswerCache redisSemanticAnswerCache(
                RedisClient answerCacheRedis,
                EmbeddingModel embeddingModel,
                JsonMapper jsonMapper,
                AnswerCacheProperties properties) {
            RedisVectorStore store = RedisVectorStore.builder(answerCacheRedis, embeddingModel)
                    .indexName("auditflow-answer-cache")
                    .prefix(RedisSemanticAnswerCache.VECTOR_PREFIX)
                    .metadataFields(MetadataField.tag(RedisSemanticAnswerCache.SCOPE))
                    .distanceMetric(RedisVectorStore.DistanceMetric.COSINE)
                    .initializeSchema(true)
                    .build();
            try {
                store.afterPropertiesSet();
            } catch (RuntimeException e) {
                // Redis down at startup: the cache degrades to misses, the API still starts.
                LoggerFactory.getLogger(AnswerCacheConfig.class)
                        .warn("Answer cache index not created ({}); every lookup will miss", e.getMessage());
            }
            return new RedisSemanticAnswerCache(store, answerCacheRedis, jsonMapper, properties);
        }
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(name = "auditflow.cache.enabled", havingValue = "false", matchIfMissing = true)
    static class Disabled {

        @Bean
        AnswerCache noopAnswerCache() {
            return new NoopAnswerCache();
        }
    }
}
