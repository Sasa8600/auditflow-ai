package com.auditflow.worker.adapter.out.llm;

import com.auditflow.worker.application.port.out.DocumentTextReader;
import com.auditflow.worker.domain.invoice.RawDocument;
import org.springframework.stereotype.Component;

/** PDF text layer for indexing (P3); XML and images are indexed from the extracted invoice only. */
@Component
class PdfDocumentTextReader implements DocumentTextReader {

    @Override
    public boolean supports(RawDocument document) {
        return "application/pdf".equals(document.mimeType());
    }

    @Override
    public String read(RawDocument document) {
        return PdfText.read(document);
    }
}
