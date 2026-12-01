package com.auditflow.api.application;

import com.auditflow.api.application.port.in.GetDocumentUseCase;
import com.auditflow.api.application.port.in.UploadDocumentCommand;
import com.auditflow.api.application.port.in.UploadDocumentUseCase;
import com.auditflow.api.application.port.in.UploadResult;
import com.auditflow.api.application.port.out.DocumentEventPublisher;
import com.auditflow.api.application.port.out.DocumentRepository;
import com.auditflow.api.application.port.out.DuplicateDocumentException;
import com.auditflow.api.application.port.out.EventPublishException;
import com.auditflow.api.application.port.out.FileStorage;
import com.auditflow.api.domain.Document;
import java.time.Clock;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Upload flow: validate, de-duplicate (idempotency key, then content hash), store the file, insert
 * the document, publish {@code doc.ingested}. If publishing fails the insert and the file are
 * compensated so a client retry starts clean. A transactional outbox replaces this in a later phase.
 */
public class DocumentService implements UploadDocumentUseCase, GetDocumentUseCase {

    private static final Logger log = LoggerFactory.getLogger(DocumentService.class);

    private final DocumentRepository repository;
    private final FileStorage storage;
    private final DocumentEventPublisher publisher;
    private final Set<String> allowedContentTypes;
    private final Clock clock;
    private final Supplier<String> idGenerator;

    public DocumentService(
            DocumentRepository repository,
            FileStorage storage,
            DocumentEventPublisher publisher,
            Set<String> allowedContentTypes,
            Clock clock) {
        this(
                repository,
                storage,
                publisher,
                allowedContentTypes,
                clock,
                () -> UUID.randomUUID().toString());
    }

    DocumentService(
            DocumentRepository repository,
            FileStorage storage,
            DocumentEventPublisher publisher,
            Set<String> allowedContentTypes,
            Clock clock,
            Supplier<String> idGenerator) {
        this.repository = repository;
        this.storage = storage;
        this.publisher = publisher;
        this.allowedContentTypes = Set.copyOf(allowedContentTypes);
        this.clock = clock;
        this.idGenerator = idGenerator;
    }

    @Override
    public UploadResult upload(UploadDocumentCommand command) {
        validate(command);

        Optional<Document> existing = findExisting(command.tenantId(), command.idempotencyKey(), null);
        if (existing.isPresent()) {
            return duplicate(existing.get());
        }
        String sha256 = Checksums.sha256(command.content());
        existing = repository.findBySha256(command.tenantId(), sha256);
        if (existing.isPresent()) {
            return duplicate(existing.get());
        }

        String documentId = idGenerator.get();
        String path = storage.store(command.tenantId(), documentId, command.content());
        Document document = Document.received(
                documentId,
                command.tenantId(),
                command.fileName(),
                command.contentType(),
                command.content().length,
                sha256,
                path,
                command.idempotencyKey(),
                clock.instant());

        try {
            repository.insert(document);
        } catch (DuplicateDocumentException race) {
            storage.delete(path);
            return findExisting(command.tenantId(), command.idempotencyKey(), sha256)
                    .map(this::duplicate)
                    .orElseThrow(() -> race);
        }

        try {
            publisher.publishIngested(document, command.correlationId());
        } catch (EventPublishException e) {
            log.warn("Publishing doc.ingested failed for {}, compensating", documentId, e);
            repository.deleteById(documentId);
            storage.delete(path);
            throw e;
        }

        log.info("Document {} received ({} bytes, {})", documentId, document.sizeBytes(), document.contentType());
        return new UploadResult(documentId, document.status(), false);
    }

    @Override
    public Document get(String tenantId, String documentId) {
        return repository
                .findById(documentId)
                .filter(d -> d.belongsTo(tenantId))
                .orElseThrow(() -> new DocumentNotFoundException(documentId));
    }

    private void validate(UploadDocumentCommand command) {
        if (command.content().length == 0) {
            throw new InvalidUploadException(InvalidUploadException.Reason.EMPTY_FILE, "File is empty");
        }
        if (command.contentType() == null || !allowedContentTypes.contains(command.contentType())) {
            throw new InvalidUploadException(
                    InvalidUploadException.Reason.UNSUPPORTED_MEDIA_TYPE,
                    "Unsupported content type " + command.contentType() + "; allowed: " + allowedContentTypes);
        }
    }

    private Optional<Document> findExisting(String tenantId, String idempotencyKey, String sha256) {
        Optional<Document> byKey =
                idempotencyKey == null ? Optional.empty() : repository.findByIdempotencyKey(tenantId, idempotencyKey);
        if (byKey.isPresent() || sha256 == null) {
            return byKey;
        }
        return repository.findBySha256(tenantId, sha256);
    }

    private UploadResult duplicate(Document document) {
        log.info("Duplicate upload, returning existing document {}", document.id());
        return new UploadResult(document.id(), document.status(), true);
    }
}
