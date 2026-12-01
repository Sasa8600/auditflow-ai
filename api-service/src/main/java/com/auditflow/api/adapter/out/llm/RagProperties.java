package com.auditflow.api.adapter.out.llm;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * RAG settings ({@code auditflow.rag.*}).
 *
 * @param topK chunks given to the model as sources
 * @param rewriteQuery rewrite the question with the LLM before retrieval (better recall for chatty
 *     questions, one extra model call; off by default to keep local latency low)
 * @param snippetChars length of the chunk snippet returned with each citation
 */
@Validated
@ConfigurationProperties("auditflow.rag")
public record RagProperties(
        @Min(1) @Max(20) int topK,
        boolean rewriteQuery,
        @Min(20) int snippetChars) {}
