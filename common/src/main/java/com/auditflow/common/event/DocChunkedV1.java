package com.auditflow.common.event;

/**
 * Payload of {@code doc.chunked} v1: a document was split, embedded and stored for retrieval.
 *
 * @param documentId document id (also the Kafka key)
 * @param chunks number of chunks stored in the vector index
 * @param embeddingModel embedding model that produced the vectors, e.g. {@code nomic-embed-text}
 * @param dimensions vector dimensions
 */
public record DocChunkedV1(String documentId, int chunks, String embeddingModel, int dimensions) {

    public static final String EVENT_TYPE = Topics.DOC_CHUNKED;
    public static final int VERSION = 1;
}
