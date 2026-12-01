package com.auditflow.api.domain.search;

import java.util.Map;

/**
 * A chunk returned by one retriever (vector or keyword), ordered by that retriever's score.
 *
 * @param chunkId chunk id (UUID)
 * @param documentId document the chunk belongs to
 * @param chunkIndex position of the chunk in its document
 * @param content chunk text
 * @param metadata chunk metadata (file name, supplier, issue date, ...)
 * @param score retriever-specific score: cosine similarity or {@code ts_rank_cd}
 */
public record RankedChunk(
        String chunkId, String documentId, int chunkIndex, String content, Map<String, Object> metadata, double score) {

    public RankedChunk {
        metadata = metadata == null ? Map.of() : Map.copyOf(metadata);
    }
}
