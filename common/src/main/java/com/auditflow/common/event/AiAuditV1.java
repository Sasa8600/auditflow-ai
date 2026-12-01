package com.auditflow.common.event;

import java.util.List;

/**
 * Payload of {@code ai.audit.events} v1: one model call (or cache hit) made for a tenant. No prompt
 * or answer text is stored, only a hash, so the audit trail itself holds no personal data.
 *
 * @param operation what made the call: {@code ask}, {@code chat}, {@code router}, {@code assistant}, ...
 * @param conversationId chat conversation, if any
 * @param agent agent that answered, if any
 * @param provider chat provider ({@code ollama} or {@code openai})
 * @param model model reported by the provider
 * @param promptSha256 SHA-256 of the user message as sent by the client
 * @param promptTokens prompt tokens reported by the provider, if any
 * @param completionTokens completion tokens reported by the provider, if any
 * @param latencyMs time spent in the model call (0 for a cache hit)
 * @param outcome {@code OK}, {@code BLOCKED} (guardrail refused) or {@code ERROR}
 * @param piiRedactions personal-data values masked before the call
 * @param cacheHit answer served from the semantic cache
 * @param citedChunkIds chunks retrieved as sources
 */
public record AiAuditV1(
        String operation,
        String conversationId,
        String agent,
        String provider,
        String model,
        String promptSha256,
        Integer promptTokens,
        Integer completionTokens,
        long latencyMs,
        String outcome,
        int piiRedactions,
        boolean cacheHit,
        List<String> citedChunkIds) {

    public static final String EVENT_TYPE = Topics.AI_AUDIT_EVENTS;
    public static final int VERSION = 1;

    public AiAuditV1 {
        citedChunkIds = citedChunkIds == null ? List.of() : List.copyOf(citedChunkIds);
    }
}
