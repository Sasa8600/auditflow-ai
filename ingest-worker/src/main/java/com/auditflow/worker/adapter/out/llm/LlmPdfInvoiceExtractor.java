package com.auditflow.worker.adapter.out.llm;

import com.auditflow.worker.application.InvoiceExtractionException;
import com.auditflow.worker.application.port.out.InvoiceExtractor;
import com.auditflow.worker.domain.invoice.Invoice;
import com.auditflow.worker.domain.invoice.RawDocument;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.springframework.ai.content.Media;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.pdf.PagePdfDocumentReader;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.stereotype.Component;
import org.springframework.util.MimeTypeUtils;

/**
 * PDFs. Digital PDFs: text via Spring AI's {@link PagePdfDocumentReader}, then the text model.
 * Scanned PDFs (almost no text layer): first pages rendered to PNG with PDFBox, then the vision
 * model.
 */
@Component
class LlmPdfInvoiceExtractor implements InvoiceExtractor {

    private final StructuredInvoiceClient client;
    private final ExtractionProperties properties;

    LlmPdfInvoiceExtractor(StructuredInvoiceClient client, ExtractionProperties properties) {
        this.client = client;
        this.properties = properties;
    }

    @Override
    public boolean supports(RawDocument document) {
        return "application/pdf".equals(document.mimeType());
    }

    @Override
    public Invoice extract(RawDocument document) {
        String text = text(document);
        if (text.strip().length() >= properties.minTextChars()) {
            return client.fromText(document.documentId(), document.fileName(), text);
        }
        return client.fromImages(document.documentId(), document.fileName(), renderPages(document));
    }

    private static String text(RawDocument document) {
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

    private List<Media> renderPages(RawDocument document) {
        try (PDDocument pdf = Loader.loadPDF(document.content())) {
            PDFRenderer renderer = new PDFRenderer(pdf);
            int pages = Math.min(pdf.getNumberOfPages(), properties.maxVisionPages());
            List<Media> images = new ArrayList<>(pages);
            for (int i = 0; i < pages; i++) {
                BufferedImage image = renderer.renderImageWithDPI(i, properties.renderDpi(), ImageType.RGB);
                var png = new ByteArrayOutputStream();
                ImageIO.write(image, "png", png);
                images.add(Media.builder()
                        .mimeType(MimeTypeUtils.IMAGE_PNG)
                        .data(new ByteArrayResource(png.toByteArray()))
                        .name("page-" + (i + 1))
                        .build());
            }
            if (images.isEmpty()) {
                throw new InvoiceExtractionException("PDF " + document.documentId() + " has no pages", null);
            }
            return images;
        } catch (IOException e) {
            throw new InvoiceExtractionException(
                    "Cannot render PDF " + document.documentId() + ": " + e.getMessage(), e);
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
