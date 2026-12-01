package com.auditflow.api.application.port.out;

/** A concurrent upload already stored the same content or idempotency key. */
public class DuplicateDocumentException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public DuplicateDocumentException(String message, Throwable cause) {
        super(message, cause);
    }
}
