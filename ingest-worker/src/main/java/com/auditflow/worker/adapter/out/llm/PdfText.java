package com.auditflow.worker.adapter.out.llm;

import com.auditflow.worker.application.InvoiceExtractionException;
import com.auditflow.worker.domain.invoice.RawDocument;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.pdf.PagePdfDocumentReader;
import org.springframework.core.io.ByteArrayResource;

/** Text layer of a PDF via Spring AI's {@link PagePdfDocumentReader}, one page per paragraph. */
final class PdfText {

    private PdfText() {}

    static String read(RawDocument document) {
        try {
            List<Document> pages = new PagePdfDocumentReader(new NamedResource(document)).get();
            return pages.stream()
                    .map(Document::getText)
                    .filter(t -> t != null && !t.isBlank())
                    .map(t -> t.replaceAll("[ \\t]+", " ").strip()) // layout spaces cost tokens
                    .collect(Collectors.joining("\n\n"));
        } catch (RuntimeException e) {
            throw new InvoiceExtractionException(
                    "Document " + document.documentId() + " is not a readable PDF: " + e.getMessage(), e);
        }
    }

    /** {@link PagePdfDocumentReader} uses the resource file name in its page metadata. */
    private static final class NamedResource extends ByteArrayResource {

        private final String fileName;

        NamedResource(RawDocument document) {
            super(document.content());
            this.fileName = document.fileName() == null ? "document.pdf" : document.fileName();
        }

        @Override
        public String getFilename() {
            return fileName;
        }
    }
}
