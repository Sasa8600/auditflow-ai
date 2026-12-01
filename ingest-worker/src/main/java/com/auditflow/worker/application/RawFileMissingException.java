package com.auditflow.worker.application;

/** File not readable. Retryable: shared storage can lag behind the event. */
public class RawFileMissingException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public RawFileMissingException(String message, Throwable cause) {
        super(message, cause);
    }
}
