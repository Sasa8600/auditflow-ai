package com.auditflow.worker.application;

import com.auditflow.common.event.DocExtractedV1;
import com.auditflow.common.event.DocIngestedV1;
import com.auditflow.common.event.EventEnvelope;
import com.auditflow.worker.application.port.in.ProcessIngestedDocumentUseCase;
import com.auditflow.worker.application.port.out.DocumentStatusUpdater;
import com.auditflow.worker.application.port.out.ExtractionEventPublisher;
import com.auditflow.worker.application.port.out.InvoiceStore;
import com.auditflow.worker.application.port.out.ProcessingStepStore;
import com.auditflow.worker.application.port.out.RawFileReader;
import com.auditflow.worker.domain.ProcessingStep;
import com.auditflow.worker.domain.StepStatus;
import com.auditflow.worker.domain.invoice.ComplianceFinding;
import com.auditflow.worker.domain.invoice.RawDocument;
import com.auditflow.worker.domain.invoice.Severity;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Pipeline for one ingested document: VALIDATE (checksum, P1) then EXTRACT (P2: parse or LLM,
 * validate, store invoice + findings, publish {@code doc.extracted}). Each step is tracked in
 * {@code processing_steps}, so a redelivered event skips the steps that are already done.
 */
public class IngestedDocumentProcessor implements ProcessIngestedDocumentUseCase {

    private static final Logger log = LoggerFactory.getLogger(IngestedDocumentProcessor.class);

    private final ProcessingStepStore steps;
    private final DocumentStatusUpdater documents;
    private final RawFileReader files;
    private final InvoiceExtractionService extraction;
    private final InvoiceStore invoices;
    private final ExtractionEventPublisher events;

    public IngestedDocumentProcessor(
            ProcessingStepStore steps,
            DocumentStatusUpdater documents,
            RawFileReader files,
            InvoiceExtractionService extraction,
            InvoiceStore invoices,
            ExtractionEventPublisher events) {
        this.steps = steps;
        this.documents = documents;
        this.files = files;
        this.extraction = extraction;
        this.invoices = invoices;
        this.events = events;
    }

    @Override
    public Outcome process(EventEnvelope<DocIngestedV1> event) {
        DocIngestedV1 doc = event.payload();
        String documentId = doc.documentId();

        if (isDone(documentId, ProcessingStep.EXTRACT)) {
            log.info("Document {} already extracted, skipping duplicate event {}", documentId, event.eventId());
            return Outcome.ALREADY_DONE;
        }

        // Count the attempt before touching the file, so a missing file shows up in the attempts.
        boolean validated = isDone(documentId, ProcessingStep.VALIDATE);
        ProcessingStep first = validated ? ProcessingStep.EXTRACT : ProcessingStep.VALIDATE;
        int attempt = steps.startAttempt(documentId, first);
        log.info("Processing document {} from step {} (attempt {})", documentId, first, attempt);

        byte[] content = files.read(doc.storagePath());
        if (!validated) {
            if (!sha256(content).equalsIgnoreCase(doc.sha256())) {
                throw new ChecksumMismatchException(documentId);
            }
            steps.markDone(documentId, ProcessingStep.VALIDATE);
            documents.markValidated(documentId);
            steps.startAttempt(documentId, ProcessingStep.EXTRACT);
        }
        extract(event, content);
        return Outcome.EXTRACTED;
    }

    private void extract(EventEnvelope<DocIngestedV1> event, byte[] content) {
        DocIngestedV1 doc = event.payload();
        String documentId = doc.documentId();
        log.info("Extracting document {} ({})", documentId, doc.contentType());

        var result = extraction.extract(new RawDocument(documentId, doc.fileName(), doc.contentType(), content));
        // Idempotent: a retry after a failed publish replaces the same invoice.
        String invoiceId = invoices.save(event.tenantId(), documentId, result.invoice(), result.findings());
        int high = (int) result.findings().stream()
                .map(ComplianceFinding::severity)
                .filter(Severity.HIGH::equals)
                .count();
        events.publishExtracted(
                event.tenantId(),
                event.correlationId(),
                new DocExtractedV1(
                        documentId,
                        invoiceId,
                        result.invoice().source().name(),
                        result.invoice().confidence(),
                        result.findings().size(),
                        high));

        steps.markDone(documentId, ProcessingStep.EXTRACT);
        documents.markExtracted(documentId);
        log.info(
                "Document {} extracted via {} (confidence {}, {} finding(s), {} high)",
                documentId,
                result.invoice().source(),
                result.invoice().confidence(),
                result.findings().size(),
                high);
    }

    private boolean isDone(String documentId, ProcessingStep step) {
        return steps.status(documentId, step).filter(StepStatus.DONE::equals).isPresent();
    }

    static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
