package com.auditflow.worker.domain.index;

/**
 * Outcome of indexing one document.
 *
 * @param chunks number of chunks stored
 * @param embeddingModel model that produced the vectors
 * @param dimensions vector dimensions
 */
public record IndexResult(int chunks, String embeddingModel, int dimensions) {}
