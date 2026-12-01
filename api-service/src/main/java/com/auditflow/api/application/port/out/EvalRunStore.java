package com.auditflow.api.application.port.out;

import com.auditflow.api.domain.eval.EvalRun;
import java.util.Optional;

/** Persists evaluation runs ({@code eval_runs}) and publishes their scores (metrics). */
public interface EvalRunStore {

    void save(EvalRun run);

    Optional<EvalRun> latest(String tenantId);
}
