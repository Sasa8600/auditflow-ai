package com.auditflow.worker.application.port.out;

import com.auditflow.worker.domain.invoice.Invoice;
import com.auditflow.worker.domain.invoice.RawDocument;

/**
 * Turns a raw document into an {@link Invoice} (strategy pattern). Implementations: deterministic
 * FatturaPA XML parser, LLM structured output for PDFs, vision LLM for images.
 */
public interface InvoiceExtractor {

    /** {@code true} when this extractor can handle the document's type. */
    boolean supports(RawDocument document);

    /**
     * @throws com.auditflow.worker.application.InvoiceExtractionException when the content is not a
     *     readable invoice (not retryable)
     * @throws com.auditflow.worker.application.ExtractionUnavailableException when a dependency such
     *     as the LLM is down (retryable)
     */
    Invoice extract(RawDocument document);
}
