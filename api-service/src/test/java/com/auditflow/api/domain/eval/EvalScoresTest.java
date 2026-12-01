package com.auditflow.api.domain.eval;

import static org.assertj.core.api.Assertions.assertThat;

import com.auditflow.api.domain.chat.AgentType;
import java.util.List;
import org.junit.jupiter.api.Test;

class EvalScoresTest {

    @Test
    void aggregatesOnlyOverApplicableCases() {
        var results = List.of(
                new EvalCaseResult("a", AgentType.DOCUMENT_QA, true, 1.0, true, true, null, 100, "x", null),
                new EvalCaseResult("b", AgentType.DOCUMENT_QA, true, 0.5, false, false, null, 300, "y", null),
                new EvalCaseResult("c", AgentType.SPEND_ANALYST, false, null, null, null, null, 0, null, null),
                new EvalCaseResult("d", null, false, null, null, null, null, 0, null, null));

        EvalScores s = EvalScores.of(results);

        assertThat(s.routingAccuracy()).isEqualTo(0.5);
        assertThat(s.factRecall()).isEqualTo(0.75);
        assertThat(s.citationRate()).isEqualTo(0.5);
        assertThat(s.relevancyRate()).isEqualTo(0.5);
        assertThat(s.groundednessRate()).isNull();
        assertThat(s.p50LatencyMs()).isEqualTo(100);
        assertThat(s.p95LatencyMs()).isEqualTo(300);
    }

    @Test
    void emptyRunIsZero() {
        EvalScores s = EvalScores.of(List.of());

        assertThat(s.routingAccuracy()).isZero();
        assertThat(s.factRecall()).isNull();
        assertThat(s.p95LatencyMs()).isZero();
    }
}
