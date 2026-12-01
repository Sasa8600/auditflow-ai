package com.auditflow.worker.adapter.out.vector;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Chunking and embedding settings ({@code auditflow.indexing.*}).
 *
 * @param embeddingModel name of the embedding model, reported in {@code doc.chunked}; set per profile
 * @param dimensions vector dimensions of the {@code document_chunk.embedding} column
 * @param chunkSize target chunk size in tokens
 * @param minChunkSizeChars a chunk is cut at the last sentence end after this many characters
 * @param maxRawTextChars PDF text appended to the invoice text is cut after this many characters
 */
@Validated
@ConfigurationProperties("auditflow.indexing")
public record IndexingProperties(
        @NotBlank String embeddingModel,
        @Min(1) int dimensions,
        @Min(50) int chunkSize,
        @Min(10) int minChunkSizeChars,
        @Min(0) int maxRawTextChars) {}
