package com.auditflow.worker.application;

/** The document or its invoice is gone, so there is nothing to index. Not retryable. */
public class IndexSourceMissingException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public IndexSourceMissingException(String message) {
        super(message);
    }
}
