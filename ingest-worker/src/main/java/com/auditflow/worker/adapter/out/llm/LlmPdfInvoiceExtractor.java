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
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.springframework.ai.content.Media;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.stereotype.Component;
import org.springframework.util.MimeTypeUtils;

/**
 * PDFs. Digital PDFs: text via Spring AI's {@code PagePdfDocumentReader} ({@link PdfText}), then the text model.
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
        String text = PdfText.read(document);
        if (text.strip().length() >= properties.minTextChars()) {
            return client.fromText(document.documentId(), document.fileName(), text);
        }
        return client.fromImages(document.documentId(), document.fileName(), renderPages(document));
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
}
