package com.auditflow.worker.application.port.out;

import com.auditflow.worker.domain.index.StoredDocument;
import java.util.Optional;

/** Read access to the {@code documents} collection owned by api-service. */
public interface DocumentCatalog {

    Optional<StoredDocument> find(String documentId);
}
