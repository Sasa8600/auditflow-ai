package com.auditflow.common.event;

/** Kafka topic names. Keep in sync with docs/events.md. */
public final class Topics {

    public static final String DOC_INGESTED = "doc.ingested";
    public static final String DOC_EXTRACTED = "doc.extracted";
    public static final String DOC_CHUNKED = "doc.chunked";
    public static final String DOC_FAILED = "doc.failed";
    public static final String AI_AUDIT_EVENTS = "ai.audit.events";

    /** Kafka header carrying the request correlation id. */
    public static final String HEADER_CORRELATION_ID = "correlationId";

    private Topics() {}
}
