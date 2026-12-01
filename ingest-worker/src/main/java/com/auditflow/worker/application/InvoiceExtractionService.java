package com.auditflow.worker.application;

import com.auditflow.worker.application.port.out.InvoiceExtractor;
import com.auditflow.worker.domain.invoice.ComplianceFinding;
import com.auditflow.worker.domain.invoice.Invoice;
import com.auditflow.worker.domain.invoice.RawDocument;
import java.util.List;

/**
 * Picks the first extractor that supports the document (chain of responsibility: XML parser
 * first, then LLM extractors), validates the result and adjusts the confidence.
 */
public class InvoiceExtractionService {

    private final List<InvoiceExtractor> extractors;
    private final InvoiceValidator validator;

    /** @param extractors in priority order; the deterministic XML parser must come first */
    public InvoiceExtractionService(List<InvoiceExtractor> extractors, InvoiceValidator validator) {
        this.extractors = List.copyOf(extractors);
        this.validator = validator;
    }

    public Result extract(RawDocument document) {
        InvoiceExtractor extractor = extractors.stream()
                .filter(e -> e.supports(document))
                .findFirst()
                .orElseThrow(() -> new UnsupportedDocumentException(document.documentId(), document.contentType()));
        Invoice invoice = extractor.extract(document);
        List<ComplianceFinding> findings = validator.validate(invoice);
        return new Result(
                invoice.withConfidence(InvoiceValidator.adjustConfidence(invoice.confidence(), findings)), findings);
    }

    /**
     * @param invoice extracted invoice with adjusted confidence
     * @param findings compliance findings, most severe first
     */
    public record Result(Invoice invoice, List<ComplianceFinding> findings) {}
}
