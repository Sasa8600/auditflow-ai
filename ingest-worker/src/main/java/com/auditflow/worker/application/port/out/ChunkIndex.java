package com.auditflow.worker.application.port.out;

import com.auditflow.worker.domain.index.IndexResult;
import com.auditflow.worker.domain.index.IndexableDocument;

/** Vector index of document chunks. */
public interface ChunkIndex {

    /**
     * Splits the document into chunks, embeds them and stores them, replacing any chunks the
     * document had before. Must be idempotent per document.
     */
    IndexResult replace(IndexableDocument document);
}
