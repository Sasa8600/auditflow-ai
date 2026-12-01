package com.auditflow.worker.application.port.out;

import com.auditflow.worker.domain.ProcessingStep;
import com.auditflow.worker.domain.StepStatus;
import java.util.Optional;

/** Idempotency and attempt tracking, keyed by {@code (documentId, step)}. */
public interface ProcessingStepStore {

    Optional<StepStatus> status(String documentId, ProcessingStep step);

    /** Marks the step IN_PROGRESS and returns the attempt number (1-based). */
    int startAttempt(String documentId, ProcessingStep step);

    int attempts(String documentId, ProcessingStep step);

    void markDone(String documentId, ProcessingStep step);

    void markFailed(String documentId, ProcessingStep step, String error);
}
