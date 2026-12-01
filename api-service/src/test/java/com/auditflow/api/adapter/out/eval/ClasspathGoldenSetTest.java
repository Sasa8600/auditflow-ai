package com.auditflow.api.adapter.out.eval;

import static org.assertj.core.api.Assertions.assertThat;

import com.auditflow.api.domain.chat.AgentType;
import com.auditflow.api.domain.eval.EvalCase;
import java.util.HashSet;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.databind.json.JsonMapper;

/** Guards the shipped golden set: parses, unique ids, every agent covered, answered cases have facts. */
class ClasspathGoldenSetTest {

    private final List<EvalCase> cases = new ClasspathGoldenSet(
                    JsonMapper.builder().build(), new ClassPathResource("evals/golden-set.json"))
            .cases();

    @Test
    void goldenSetIsWellFormed() {
        assertThat(cases).hasSizeGreaterThanOrEqualTo(10);
        assertThat(new HashSet<>(cases.stream().map(EvalCase::id).toList())).hasSameSizeAs(cases);
        assertThat(cases.stream().map(EvalCase::expectedAgent).distinct())
                .containsExactlyInAnyOrder(AgentType.values());
        assertThat(cases.stream().filter(EvalCase::answered))
                .allSatisfy(c -> assertThat(c.expectedFacts()).isNotEmpty());
    }
}
