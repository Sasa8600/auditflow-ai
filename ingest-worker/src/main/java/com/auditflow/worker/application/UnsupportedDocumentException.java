package com.auditflow.worker.application;

/** No extractor supports the document's content type. Not retryable. */
public class UnsupportedDocumentException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public UnsupportedDocumentException(String documentId, String contentType) {
        super("No extractor for document " + documentId + " with content type '" + contentType + "'");
    }
}
