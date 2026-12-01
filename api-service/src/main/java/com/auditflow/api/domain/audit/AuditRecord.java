package com.auditflow.api.domain.audit;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * One audited model call. Holds metadata only: the prompt is kept as a SHA-256 hash.
 *
 * @param id unique id (Kafka event id, Mongo {@code _id})
 * @param occurredAt when the call finished
 * @param tenantId tenant the call was made for ({@code unknown} for tenant-less calls)
 * @param correlationId HTTP correlation id, if known
 * @param operation {@code ask}, {@code chat}, {@code router}, ...
 * @param conversationId chat conversation, if any
 * @param agent agent that answered, if any
 * @param provider chat provider
 * @param model model reported by the provider
 * @param promptSha256 SHA-256 of the user message
 * @param promptTokens prompt tokens, if reported
 * @param completionTokens completion tokens, if reported
 * @param latencyMs model latency
 * @param outcome result of the call
 * @param piiRedactions values masked by the PII guardrail
 * @param cacheHit served from the semantic cache
 * @param citedChunkIds chunks retrieved as sources
 */
public record AuditRecord(
        String id,
        Instant occurredAt,
        String tenantId,
        String correlationId,
        String operation,
        String conversationId,
        String agent,
        String provider,
        String model,
        String promptSha256,
        Integer promptTokens,
        Integer completionTokens,
        long latencyMs,
        Outcome outcome,
        int piiRedactions,
        boolean cacheHit,
        List<String> citedChunkIds) {

    public AuditRecord {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(occurredAt, "occurredAt");
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(outcome, "outcome");
        citedChunkIds = citedChunkIds == null ? List.of() : List.copyOf(citedChunkIds);
    }

    /** Result of an audited call. */
    public enum Outcome {
        OK,
        BLOCKED,
        ERROR
    }
}
