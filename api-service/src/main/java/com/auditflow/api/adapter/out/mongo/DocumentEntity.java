package com.auditflow.api.adapter.out.mongo;

import com.auditflow.api.domain.Document;
import com.auditflow.api.domain.DocumentStatus;
import java.time.Instant;
import org.springframework.data.annotation.Id;

/** MongoDB representation of {@link Document} (collection {@code documents}). */
@org.springframework.data.mongodb.core.mapping.Document(DocumentEntity.COLLECTION)
record DocumentEntity(
        @Id String id,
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

    static final String COLLECTION = "documents";

    static DocumentEntity from(Document d) {
        return new DocumentEntity(
                d.id(),
                d.tenantId(),
                d.fileName(),
                d.contentType(),
                d.sizeBytes(),
                d.sha256(),
                d.storagePath(),
                d.status(),
                d.idempotencyKey(),
                d.createdAt(),
                d.updatedAt());
    }

    Document toDomain() {
        return new Document(
                id,
                tenantId,
                fileName,
                contentType,
                sizeBytes,
                sha256,
                storagePath,
                status,
                idempotencyKey,
                createdAt,
                updatedAt);
    }
}
