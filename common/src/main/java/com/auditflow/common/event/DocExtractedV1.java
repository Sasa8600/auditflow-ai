package com.auditflow.common.event;

/**
 * Payload of {@code doc.extracted} v1: an invoice was extracted and validated.
 *
 * @param documentId document id (also the Kafka key)
 * @param invoiceId id of the stored invoice
 * @param source {@code FATTURAPA_XML}, {@code LLM_PDF} or {@code LLM_VISION}
 * @param confidence extraction confidence 0..1 after validation
 * @param findings number of compliance findings
 * @param highFindings number of findings with severity HIGH
 */
public record DocExtractedV1(
        String documentId, String invoiceId, String source, double confidence, int findings, int highFindings) {

    public static final String EVENT_TYPE = Topics.DOC_EXTRACTED;
    public static final int VERSION = 1;
}
