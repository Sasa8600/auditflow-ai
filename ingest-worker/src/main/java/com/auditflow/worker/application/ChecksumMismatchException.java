package com.auditflow.worker.application;

/** File content does not match the SHA-256 in the event. Not retryable: goes straight to the DLQ. */
public class ChecksumMismatchException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public ChecksumMismatchException(String documentId) {
        super("SHA-256 mismatch for document " + documentId);
    }
}
