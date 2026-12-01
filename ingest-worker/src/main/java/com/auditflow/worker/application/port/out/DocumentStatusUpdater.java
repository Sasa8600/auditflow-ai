package com.auditflow.worker.application.port.out;

/** Updates the status shown by {@code GET /api/v1/documents/{id}}. */
public interface DocumentStatusUpdater {

    void markValidated(String documentId);

    void markExtracted(String documentId);

    void markIndexed(String documentId);

    void markFailed(String documentId);
}
