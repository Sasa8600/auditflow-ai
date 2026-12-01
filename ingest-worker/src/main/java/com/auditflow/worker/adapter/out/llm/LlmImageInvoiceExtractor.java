package com.auditflow.worker.adapter.out.llm;

import com.auditflow.worker.application.port.out.InvoiceExtractor;
import com.auditflow.worker.domain.invoice.Invoice;
import com.auditflow.worker.domain.invoice.RawDocument;
import java.util.List;
import java.util.Set;
import org.springframework.ai.content.Media;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.stereotype.Component;
import org.springframework.util.MimeTypeUtils;

/** Photos and scans (JPEG/PNG): multimodal prompt to the vision model. */
@Component
class LlmImageInvoiceExtractor implements InvoiceExtractor {

    private static final Set<String> IMAGE_TYPES = Set.of("image/jpeg", "image/png");

    private final StructuredInvoiceClient client;

    LlmImageInvoiceExtractor(StructuredInvoiceClient client) {
        this.client = client;
    }

    @Override
    public boolean supports(RawDocument document) {
        return IMAGE_TYPES.contains(document.mimeType());
    }

    @Override
    public Invoice extract(RawDocument document) {
        Media image = Media.builder()
                .mimeType(MimeTypeUtils.parseMimeType(document.mimeType()))
                .data(new ByteArrayResource(document.content()))
                .build();
        return client.fromImages(document.documentId(), document.fileName(), List.of(image));
    }
}
