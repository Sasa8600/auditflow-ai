package com.auditflow.api.application;

/** Document does not exist for the calling tenant. */
public class DocumentNotFoundException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public DocumentNotFoundException(String documentId) {
        super("Document " + documentId + " not found");
    }
}
