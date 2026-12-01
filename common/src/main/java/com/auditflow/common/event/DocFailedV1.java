package com.auditflow.common.event;

/**
 * Payload of {@code doc.failed} v1 (dead-letter topic).
 *
 * @param documentId document id, or {@code unknown} when the source event could not be parsed
 * @param step processing step that failed, e.g. {@code VALIDATE}
 * @param attempts number of delivery attempts before giving up
 * @param errorType simple class name of the root cause
 * @param message human-readable error message
 * @param sourceTopic topic of the failed record
 * @param sourcePartition partition of the failed record
 * @param sourceOffset offset of the failed record
 */
public record DocFailedV1(
        String documentId,
        String step,
        int attempts,
        String errorType,
        String message,
        String sourceTopic,
        int sourcePartition,
        long sourceOffset) {

    public static final String EVENT_TYPE = Topics.DOC_FAILED;
    public static final int VERSION = 1;
}
