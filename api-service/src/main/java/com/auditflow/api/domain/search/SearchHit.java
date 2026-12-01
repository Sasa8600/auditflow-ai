package com.auditflow.api.domain.search;

import java.util.Map;

/**
 * A chunk after hybrid search, with its fused score and where each retriever ranked it.
 *
 * @param chunkId chunk id (UUID)
 * @param documentId document the chunk belongs to
 * @param chunkIndex position of the chunk in its document
 * @param content chunk text
 * @param metadata chunk metadata
 * @param score Reciprocal Rank Fusion score (higher is better)
 * @param vectorRank 1-based rank in the vector results, {@code null} if not found there
 * @param keywordRank 1-based rank in the full-text results, {@code null} if not found there
 */
public record SearchHit(
        String chunkId,
        String documentId,
        int chunkIndex,
        String content,
        Map<String, Object> metadata,
        double score,
        Integer vectorRank,
        Integer keywordRank) {

    public SearchHit {
        metadata = metadata == null ? Map.of() : Map.copyOf(metadata);
    }

    /** Original file name, if known. */
    public String fileName() {
        Object name = metadata.get("fileName");
        return name == null ? null : name.toString();
    }
}
