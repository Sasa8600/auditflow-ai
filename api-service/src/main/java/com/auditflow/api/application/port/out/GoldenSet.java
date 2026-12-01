package com.auditflow.api.application.port.out;

import com.auditflow.api.domain.eval.EvalCase;
import java.util.List;

/** The curated questions with expected agents and facts ({@code evals/golden-set.json}). */
public interface GoldenSet {

    List<EvalCase> cases();
}
