package com.auditflow.worker.domain;

/**
 * Pipeline steps tracked in {@code processing_steps}: VALIDATE (P1), EXTRACT (P2), INDEX (P3: chunk
 * and embed in one step, because the vector store writes both together).
 */
public enum ProcessingStep {
    VALIDATE,
    EXTRACT,
    INDEX
}
