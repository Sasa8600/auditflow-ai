package com.auditflow.api.domain.guardrail;

import java.util.Map;

/**
 * Result of redacting one text.
 *
 * @param text text with personal data replaced by placeholders
 * @param counts how many values of each type were replaced
 */
public record Redaction(String text, Map<PiiType, Integer> counts) {

    public Redaction {
        counts = Map.copyOf(counts);
    }

    public int total() {
        return counts.values().stream().mapToInt(Integer::intValue).sum();
    }
}
