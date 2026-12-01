package com.auditflow.worker.application;

/** The document is not a readable invoice. Not retryable: the same bytes fail the same way. */
public class InvoiceExtractionException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public InvoiceExtractionException(String message, Throwable cause) {
        super(message, cause);
    }
}
