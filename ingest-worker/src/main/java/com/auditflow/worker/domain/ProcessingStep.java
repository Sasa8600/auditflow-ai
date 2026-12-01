package com.auditflow.worker.domain;

/** Pipeline steps tracked in {@code processing_steps}. P1 has VALIDATE; EXTRACT/CHUNK/EMBED follow. */
public enum ProcessingStep {
    VALIDATE,
    EXTRACT,
    CHUNK,
    EMBED
}
