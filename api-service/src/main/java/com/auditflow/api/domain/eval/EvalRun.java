package com.auditflow.api.domain.eval;

import java.time.Instant;
import java.util.List;

/**
 * One evaluation of the golden set against the configured models.
 *
 * @param id run id
 * @param tenantId tenant whose documents were used
 * @param startedAt start
 * @param finishedAt end
 * @param provider chat provider
 * @param model chat model reported by the provider (first answered case)
 * @param judged LLM-as-judge evaluators were run
 * @param scores aggregates
 * @param results per case
 */
public record EvalRun(
        String id,
        String tenantId,
        Instant startedAt,
        Instant finishedAt,
        String provider,
        String model,
        boolean judged,
        EvalScores scores,
        List<EvalCaseResult> results) {

    public EvalRun {
        results = results == null ? List.of() : List.copyOf(results);
    }
}
