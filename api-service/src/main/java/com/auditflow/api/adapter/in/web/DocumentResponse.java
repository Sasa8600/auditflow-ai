package com.auditflow.api.adapter.in.web;

import com.auditflow.api.domain.Document;
import java.time.Instant;

/** Public view of a document; storage path and idempotency key stay internal. */
public record DocumentResponse(
        String documentId,
        String fileName,
        String contentType,
        long sizeBytes,
        String sha256,
        String status,
        Instant createdAt,
        Instant updatedAt) {

    static DocumentResponse from(Document d) {
        return new DocumentResponse(
                d.id(),
                d.fileName(),
                d.contentType(),
                d.sizeBytes(),
                d.sha256(),
                d.status().name(),
                d.createdAt(),
                d.updatedAt());
    }
}
