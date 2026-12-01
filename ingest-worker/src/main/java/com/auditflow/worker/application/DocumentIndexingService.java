package com.auditflow.worker.application;

import com.auditflow.common.event.DocChunkedV1;
import com.auditflow.common.event.DocExtractedV1;
import com.auditflow.common.event.EventEnvelope;
import com.auditflow.worker.application.port.in.IndexExtractedDocumentUseCase;
import com.auditflow.worker.application.port.out.ChunkIndex;
import com.auditflow.worker.application.port.out.DocumentCatalog;
import com.auditflow.worker.application.port.out.DocumentStatusUpdater;
import com.auditflow.worker.application.port.out.DocumentTextReader;
import com.auditflow.worker.application.port.out.IndexingEventPublisher;
import com.auditflow.worker.application.port.out.InvoiceStore;
import com.auditflow.worker.application.port.out.ProcessingStepStore;
import com.auditflow.worker.application.port.out.RawFileReader;
import com.auditflow.worker.domain.ProcessingStep;
import com.auditflow.worker.domain.StepStatus;
import com.auditflow.worker.domain.index.IndexResult;
import com.auditflow.worker.domain.index.IndexableDocument;
import com.auditflow.worker.domain.index.StoredDocument;
import com.auditflow.worker.domain.invoice.RawDocument;
import com.auditflow.worker.domain.invoice.StoredInvoice;
import java.util.HashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * INDEX step (P3), triggered by {@code doc.extracted}: render the invoice (plus the PDF text layer)
 * as text, then chunk + embed + store it in pgvector, publish {@code doc.chunked} and set the
 * document status to INDEXED. Runs in its own consumer group, so extraction and indexing scale and
 * fail independently.
 */
public class DocumentIndexingService implements IndexExtractedDocumentUseCase {

    private static final Logger log = LoggerFactory.getLogger(DocumentIndexingService.class);

    private final ProcessingStepStore steps;
    private final DocumentCatalog catalog;
    private final InvoiceStore invoices;
    private final RawFileReader files;
    private final DocumentTextReader textReader;
    private final InvoiceTextRenderer renderer;
    private final ChunkIndex index;
    private final IndexingEventPublisher events;
    private final DocumentStatusUpdater documents;

    public DocumentIndexingService(
            ProcessingStepStore steps,
            DocumentCatalog catalog,
            InvoiceStore invoices,
            RawFileReader files,
            DocumentTextReader textReader,
            InvoiceTextRenderer renderer,
            ChunkIndex index,
            IndexingEventPublisher events,
            DocumentStatusUpdater documents) {
        this.steps = steps;
        this.catalog = catalog;
        this.invoices = invoices;
        this.files = files;
        this.textReader = textReader;
        this.renderer = renderer;
        this.index = index;
        this.events = events;
        this.documents = documents;
    }

    @Override
    public Outcome index(EventEnvelope<DocExtractedV1> event) {
        String documentId = event.payload().documentId();
        if (steps.status(documentId, ProcessingStep.INDEX)
                .filter(StepStatus.DONE::equals)
                .isPresent()) {
            log.info("Document {} already indexed, skipping duplicate event {}", documentId, event.eventId());
            return Outcome.ALREADY_DONE;
        }
        int attempt = steps.startAttempt(documentId, ProcessingStep.INDEX);
        log.info("Indexing document {} (attempt {})", documentId, attempt);

        StoredDocument document = catalog.find(documentId)
                .orElseThrow(() -> new IndexSourceMissingException("Document " + documentId + " not found"));
        StoredInvoice invoice = invoices.find(documentId)
                .orElseThrow(() -> new IndexSourceMissingException("Invoice of " + documentId + " not found"));

        String text = renderer.render(document.fileName(), invoice, rawText(document));
        Map<String, Object> metadata = new HashMap<>(
                InvoiceTextRenderer.metadata(document.fileName(), document.contentType(), invoice.invoice()));
        // Idempotent: replace() deletes the document's old chunks first and uses deterministic ids.
        IndexResult result = index.replace(new IndexableDocument(documentId, event.tenantId(), text, metadata));

        events.publishChunked(
                event.tenantId(),
                event.correlationId(),
                new DocChunkedV1(documentId, result.chunks(), result.embeddingModel(), result.dimensions()));
        steps.markDone(documentId, ProcessingStep.INDEX);
        documents.markIndexed(documentId);
        log.info(
                "Document {} indexed: {} chunk(s), model {} ({} dims)",
                documentId,
                result.chunks(),
                result.embeddingModel(),
                result.dimensions());
        return Outcome.INDEXED;
    }

    private String rawText(StoredDocument document) {
        if (document.storagePath() == null) {
            return "";
        }
        var probe = new RawDocument(document.documentId(), document.fileName(), document.contentType(), new byte[0]);
        if (!textReader.supports(probe)) {
            return "";
        }
        byte[] content = files.read(document.storagePath());
        return textReader.read(
                new RawDocument(document.documentId(), document.fileName(), document.contentType(), content));
    }
}
