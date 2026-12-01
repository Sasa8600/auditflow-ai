package com.auditflow.worker.domain;

/** State of one processing step for one document. */
public enum StepStatus {
    IN_PROGRESS,
    DONE,
    FAILED
}
