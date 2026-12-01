package com.auditflow.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.auditflow.api.application.port.out.EvalRunStore;
import com.auditflow.api.domain.chat.AgentType;
import com.auditflow.api.domain.eval.EvalCaseResult;
import com.auditflow.api.domain.eval.EvalRun;
import com.auditflow.api.domain.eval.EvalScores;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Eval runs round-trip through MongoDB (records, nullable metrics) and the latest one wins. */
class EvalRunStoreIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private EvalRunStore store;

    @Test
    void keepsRunsPerTenantAndReturnsTheLatest() {
        Instant t0 = Instant.parse("2026-12-01T08:00:00Z");
        List<EvalCaseResult> results = List.of(new EvalCaseResult(
                "vat-0042", AgentType.DOCUMENT_QA, true, 1.0, true, null, null, 900, "VAT 178 [1]", null));
        store.save(run("run-old", "t-eval", t0, results));
        store.save(run("run-new", "t-eval", t0.plusSeconds(3600), results));
        store.save(run("run-other", "t-eval-other", t0.plusSeconds(7200), List.of()));

        EvalRun latest = store.latest("t-eval").orElseThrow();

        assertThat(latest.id()).isEqualTo("run-new");
        assertThat(latest.scores().relevancyRate()).isNull();
        assertThat(latest.results()).singleElement().satisfies(r -> {
            assertThat(r.routedAgent()).isEqualTo(AgentType.DOCUMENT_QA);
            assertThat(r.factRecall()).isEqualTo(1.0);
            assertThat(r.relevant()).isNull();
        });
        assertThat(store.latest("t-eval-missing")).isEmpty();
    }

    private static EvalRun run(String id, String tenant, Instant start, List<EvalCaseResult> results) {
        return new EvalRun(
                id,
                tenant,
                start,
                start.plusSeconds(60),
                "ollama",
                "qwen2.5:7b",
                false,
                EvalScores.of(results),
                results);
    }
}
