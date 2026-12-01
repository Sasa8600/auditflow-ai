package com.auditflow.api.domain.search;

import java.util.List;

/**
 * An answer generated only from retrieved document chunks.
 *
 * @param answer answer text with {@code [n]} citation markers
 * @param citations sources given to the model, in the order of their {@code [n]} numbers
 * @param provider chat provider ({@code ollama} or {@code openai})
 * @param model model that produced the answer
 * @param latencyMs end-to-end latency (retrieval + generation, or cache lookup)
 * @param cacheHit served from the semantic answer cache instead of the model
 */
public record GroundedAnswer(
        String answer, List<Citation> citations, String provider, String model, long latencyMs, boolean cacheHit) {

    public GroundedAnswer {
        citations = citations == null ? List.of() : List.copyOf(citations);
    }

    /** A freshly generated (not cached) answer. */
    public GroundedAnswer(String answer, List<Citation> citations, String provider, String model, long latencyMs) {
        this(answer, citations, provider, model, latencyMs, false);
    }

    /** The same answer served from the cache. */
    public GroundedAnswer fromCache(long lookupMs) {
        return new GroundedAnswer(answer, citations, provider, model, lookupMs, true);
    }
}
