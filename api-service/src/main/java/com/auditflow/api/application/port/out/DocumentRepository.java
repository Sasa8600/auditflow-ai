package com.auditflow.api.application.port.out;

import com.auditflow.api.domain.Document;
import java.util.Optional;

/** Persistence port for documents. */
public interface DocumentRepository {

    /**
     * Inserts a new document.
     *
     * @throws DuplicateDocumentException when the tenant already has the same content or idempotency key
     */
    Document insert(Document document);

    Optional<Document> findById(String id);

    Optional<Document> findByIdempotencyKey(String tenantId, String idempotencyKey);

    Optional<Document> findBySha256(String tenantId, String sha256);

    void deleteById(String id);
}
