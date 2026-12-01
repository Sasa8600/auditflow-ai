package com.auditflow.worker.application;

/** A dependency needed for extraction (usually the LLM) failed. Retryable with back-off. */
public class ExtractionUnavailableException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public ExtractionUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
