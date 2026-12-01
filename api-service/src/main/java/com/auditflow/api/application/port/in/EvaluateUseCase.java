package com.auditflow.api.application.port.in;

import com.auditflow.api.domain.eval.EvalRun;
import java.util.Optional;

/** Runs the golden set against the configured models and keeps the result. */
public interface EvaluateUseCase {

    /**
     * @param judge also run the LLM-as-judge evaluators (one extra model call per metric and case)
     */
    EvalRun run(String tenantId, boolean judge);

    Optional<EvalRun> latest(String tenantId);
}
