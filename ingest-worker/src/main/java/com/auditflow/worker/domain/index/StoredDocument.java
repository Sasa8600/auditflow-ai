package com.auditflow.worker.domain.index;

/**
 * Metadata of an uploaded document, as stored by api-service in {@code documents}.
 *
 * @param documentId document id
 * @param tenantId owning tenant
 * @param fileName original file name, may be {@code null}
 * @param contentType MIME type, may be {@code null}
 * @param storagePath where the raw file is stored, may be {@code null}
 */
public record StoredDocument(
        String documentId, String tenantId, String fileName, String contentType, String storagePath) {}
