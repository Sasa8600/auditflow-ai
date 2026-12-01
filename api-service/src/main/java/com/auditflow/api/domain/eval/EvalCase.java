package com.auditflow.api.domain.eval;

import com.auditflow.api.domain.chat.AgentType;
import java.util.List;
import java.util.Objects;

/**
 * One golden-set question.
 *
 * @param id stable id, e.g. {@code vat-0042-it}
 * @param question user question (EN or IT)
 * @param expectedAgent agent the router should pick
 * @param answered {@code true}: also answer it with RAG and score the answer; {@code false}: routing only
 * @param expectedFacts facts the answer must contain (numbers are compared by value, text case-insensitively)
 */
public record EvalCase(
        String id, String question, AgentType expectedAgent, boolean answered, List<String> expectedFacts) {

    public EvalCase {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(question, "question");
        Objects.requireNonNull(expectedAgent, "expectedAgent");
        expectedFacts = expectedFacts == null ? List.of() : List.copyOf(expectedFacts);
    }
}
