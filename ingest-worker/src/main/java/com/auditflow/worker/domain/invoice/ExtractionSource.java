package com.auditflow.worker.domain.invoice;

/** How an invoice was extracted. Stored as {@code invoices.source}. */
public enum ExtractionSource {
    /** Deterministic parse of an Italian e-invoice (no LLM). */
    FATTURAPA_XML,
    /** LLM structured output over text extracted from a PDF. */
    LLM_PDF,
    /** Vision LLM over an image or a scanned PDF page. */
    LLM_VISION
}
