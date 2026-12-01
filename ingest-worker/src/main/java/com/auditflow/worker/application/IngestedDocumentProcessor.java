package com.auditflow.worker.application;

import com.auditflow.common.event.DocIngestedV1;
import com.auditflow.common.event.EventEnvelope;
import com.auditflow.worker.application.port.in.ProcessIngestedDocumentUseCase;
import com.auditflow.worker.application.port.out.DocumentStatusUpdater;
import com.auditflow.worker.application.port.out.ProcessingStepStore;
import com.auditflow.worker.application.port.out.RawFileReader;
import com.auditflow.worker.domain.ProcessingStep;
import com.auditflow.worker.domain.StepStatus;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * P1 step: verify the stored file matches the announced checksum, then mark the document
 * VALIDATED. Extraction (P2) plugs in after this step.
 */
public class IngestedDocumentProcessor implements ProcessIngestedDocumentUseCase {

    private static final Logger log = LoggerFactory.getLogger(IngestedDocumentProcessor.class);
    private static final ProcessingStep STEP = ProcessingStep.VALIDATE;

    private final ProcessingStepStore steps;
    private final DocumentStatusUpdater documents;
    private final RawFileReader files;

    public IngestedDocumentProcessor(ProcessingStepStore steps, DocumentStatusUpdater documents, RawFileReader files) {
        this.steps = steps;
        this.documents = documents;
        this.files = files;
    }

    @Override
    public Outcome process(EventEnvelope<DocIngestedV1> event) {
        DocIngestedV1 doc = event.payload();
        String documentId = doc.documentId();

        Optional<StepStatus> current = steps.status(documentId, STEP);
        if (current.filter(StepStatus.DONE::equals).isPresent()) {
            log.info("Document {} already validated, skipping duplicate event {}", documentId, event.eventId());
            return Outcome.ALREADY_DONE;
        }

        int attempt = steps.startAttempt(documentId, STEP);
        log.info("Validating document {} (attempt {})", documentId, attempt);

        byte[] content = files.read(doc.storagePath());
        if (!sha256(content).equalsIgnoreCase(doc.sha256())) {
            throw new ChecksumMismatchException(documentId);
        }

        steps.markDone(documentId, STEP);
        documents.markValidated(documentId);
        log.info("Document {} validated", documentId);
        return Outcome.VALIDATED;
    }

    static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
