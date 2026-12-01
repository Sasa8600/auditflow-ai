package com.auditflow.api.adapter.out.vector.cache;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Semantic answer cache ({@code auditflow.cache.*}).
 *
 * @param enabled turn the Redis cache on; off = every question goes to the model
 * @param redisUri Redis Stack URI (needs the RediSearch module for vector search)
 * @param similarityThreshold cosine similarity for "same question"; high on purpose, a wrong hit is
 *     worse than a miss
 * @param ttl how long an answer may be served
 */
@Validated
@ConfigurationProperties("auditflow.cache")
public record AnswerCacheProperties(
        boolean enabled,
        String redisUri,
        @DecimalMin("0.5") @DecimalMax("1.0") double similarityThreshold,
        @NotNull Duration ttl) {}
