package com.auditflow.api.domain.search;

/**
 * A source the answer was grounded on. {@code index} matches the {@code [n]} markers in the answer.
 *
 * @param index 1-based source number as shown to the model
 * @param documentId cited document
 * @param chunkIndex cited chunk of that document
 * @param fileName original file name, may be {@code null}
 * @param snippet start of the chunk text
 * @param score fused retrieval score
 * @param cited whether the answer actually references {@code [index]}
 */
public record Citation(
        int index, String documentId, int chunkIndex, String fileName, String snippet, double score, boolean cited) {}
