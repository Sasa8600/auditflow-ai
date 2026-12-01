package com.auditflow.worker.domain.index;

import java.util.Map;

/**
 * Text of one document ready to be chunked and embedded.
 *
 * @param documentId document id; every chunk carries it so the document can be re-indexed
 * @param tenantId owning tenant; every chunk carries it so search can filter by tenant
 * @param text full text to split into chunks
 * @param metadata extra metadata copied onto every chunk (file name, supplier, issue date, ...)
 */
public record IndexableDocument(String documentId, String tenantId, String text, Map<String, Object> metadata) {

    public IndexableDocument {
        metadata = metadata == null ? Map.of() : Map.copyOf(metadata);
    }
}
