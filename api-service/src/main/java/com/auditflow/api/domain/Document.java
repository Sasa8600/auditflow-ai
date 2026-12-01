package com.auditflow.api.domain;

import java.time.Instant;
import java.util.Objects;

/**
 * A raw document uploaded by a tenant. Framework-free domain model.
 *
 * @param idempotencyKey optional client-supplied key; {@code null} when absent
 */
public record Document(
        String id,
        String tenantId,
        String fileName,
        String contentType,
        long sizeBytes,
        String sha256,
        String storagePath,
        DocumentStatus status,
        String idempotencyKey,
        Instant createdAt,
        Instant updatedAt) {

    public Document {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(sha256, "sha256");
        Objects.requireNonNull(status, "status");
    }

    /** Creates a freshly received document. */
    public static Document received(
            String id,
            String tenantId,
            String fileName,
            String contentType,
            long sizeBytes,
            String sha256,
            String storagePath,
            String idempotencyKey,
            Instant now) {
        return new Document(
                id,
                tenantId,
                fileName,
                contentType,
                sizeBytes,
                sha256,
                storagePath,
                DocumentStatus.RECEIVED,
                idempotencyKey,
                now,
                now);
    }

    public boolean belongsTo(String tenant) {
        return tenantId.equals(tenant);
    }
}
