package com.auditflow.api.application.port.in;

import com.auditflow.api.domain.Document;

/** Reads a document's metadata and status. */
public interface GetDocumentUseCase {

    /**
     * @throws com.auditflow.api.application.DocumentNotFoundException when missing or owned by another tenant
     */
    Document get(String tenantId, String documentId);
}
