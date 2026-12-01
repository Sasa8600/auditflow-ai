package com.auditflow.api.config;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Hybrid search settings ({@code auditflow.search.*}).
 *
 * @param candidateMultiplier each retriever returns {@code topK × candidateMultiplier} candidates
 * @param rrfK Reciprocal Rank Fusion constant (60 in the original paper)
 * @param similarityThreshold minimum cosine similarity for vector hits
 */
@Validated
@ConfigurationProperties("auditflow.search")
public record SearchProperties(
        @Min(1) int candidateMultiplier,
        @Min(1) int rrfK,
        @DecimalMin("0.0") @DecimalMax("1.0") double similarityThreshold) {}
