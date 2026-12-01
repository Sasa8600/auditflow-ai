package com.auditflow.common.event;

/**
 * Payload of {@code doc.ingested} v1: a raw document was stored and is ready for processing.
 *
 * @param documentId document id (also the Kafka key)
 * @param fileName original file name
 * @param contentType MIME type sent by the client
 * @param sizeBytes file size in bytes
 * @param sha256 hex SHA-256 of the file content, used for integrity checks and dedupe
 * @param storagePath where the raw file is stored
 */
public record DocIngestedV1(
        String documentId, String fileName, String contentType, long sizeBytes, String sha256, String storagePath) {

    public static final String EVENT_TYPE = Topics.DOC_INGESTED;
    public static final int VERSION = 1;
}
