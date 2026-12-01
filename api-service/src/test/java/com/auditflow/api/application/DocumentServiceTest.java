package com.auditflow.api.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.auditflow.api.application.port.in.UploadDocumentCommand;
import com.auditflow.api.application.port.out.DocumentEventPublisher;
import com.auditflow.api.application.port.out.DocumentRepository;
import com.auditflow.api.application.port.out.DuplicateDocumentException;
import com.auditflow.api.application.port.out.EventPublishException;
import com.auditflow.api.application.port.out.FileStorage;
import com.auditflow.api.domain.Document;
import com.auditflow.api.domain.DocumentStatus;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DocumentServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    private static final byte[] CONTENT = "<FatturaElettronica/>".getBytes(StandardCharsets.UTF_8);
    private static final String SHA = Checksums.sha256(CONTENT);

    @Mock
    private DocumentRepository repository;

    @Mock
    private FileStorage storage;

    @Mock
    private DocumentEventPublisher publisher;

    private DocumentService service;

    @BeforeEach
    void setUp() {
        service = new DocumentService(
                repository,
                storage,
                publisher,
                Set.of("application/xml"),
                Clock.fixed(NOW, ZoneOffset.UTC),
                () -> "doc-1");
    }

    @Test
    void storesInsertsAndPublishesNewDocument() {
        when(repository.findByIdempotencyKey("t-1", "key-1")).thenReturn(Optional.empty());
        when(repository.findBySha256("t-1", SHA)).thenReturn(Optional.empty());
        when(storage.store("t-1", "doc-1", CONTENT)).thenReturn("/data/t-1/doc-1");

        var result = service.upload(command("key-1"));

        assertThat(result.documentId()).isEqualTo("doc-1");
        assertThat(result.status()).isEqualTo(DocumentStatus.RECEIVED);
        assertThat(result.duplicate()).isFalse();

        var saved = ArgumentCaptor.forClass(Document.class);
        verify(repository).insert(saved.capture());
        assertThat(saved.getValue().sha256()).isEqualTo(SHA);
        assertThat(saved.getValue().storagePath()).isEqualTo("/data/t-1/doc-1");
        assertThat(saved.getValue().sizeBytes()).isEqualTo(CONTENT.length);
        assertThat(saved.getValue().createdAt()).isEqualTo(NOW);
        verify(publisher).publishIngested(saved.getValue(), "corr-1");
    }

    @Test
    void returnsExistingDocumentForSameIdempotencyKey() {
        when(repository.findByIdempotencyKey("t-1", "key-1")).thenReturn(Optional.of(existing()));

        var result = service.upload(command("key-1"));

        assertThat(result.duplicate()).isTrue();
        assertThat(result.documentId()).isEqualTo("old");
        verify(storage, never()).store(anyString(), anyString(), any());
        verify(publisher, never()).publishIngested(any(), any());
    }

    @Test
    void returnsExistingDocumentForSameContentWithoutKey() {
        when(repository.findBySha256("t-1", SHA)).thenReturn(Optional.of(existing()));

        var result = service.upload(command(null));

        assertThat(result.duplicate()).isTrue();
        verify(repository, never()).findByIdempotencyKey(anyString(), anyString());
        verify(repository, never()).insert(any());
    }

    @Test
    void resolvesConcurrentDuplicateInsertToExistingDocument() {
        when(repository.findBySha256("t-1", SHA)).thenReturn(Optional.empty(), Optional.of(existing()));
        when(storage.store(anyString(), anyString(), any())).thenReturn("/data/t-1/doc-1");
        when(repository.insert(any())).thenThrow(new DuplicateDocumentException("dup", null));

        var result = service.upload(command(null));

        assertThat(result.duplicate()).isTrue();
        assertThat(result.documentId()).isEqualTo("old");
        verify(storage).delete("/data/t-1/doc-1");
        verify(publisher, never()).publishIngested(any(), any());
    }

    @Test
    void rethrowsDuplicateWhenRaceWinnerCannotBeFound() {
        when(repository.findBySha256("t-1", SHA)).thenReturn(Optional.empty());
        when(storage.store(anyString(), anyString(), any())).thenReturn("/p");
        when(repository.insert(any())).thenThrow(new DuplicateDocumentException("dup", null));

        assertThatThrownBy(() -> service.upload(command(null))).isInstanceOf(DuplicateDocumentException.class);
    }

    @Test
    void compensatesWhenPublishingFails() {
        when(repository.findBySha256("t-1", SHA)).thenReturn(Optional.empty());
        when(storage.store(anyString(), anyString(), any())).thenReturn("/data/t-1/doc-1");
        doThrow(new EventPublishException("down", null)).when(publisher).publishIngested(any(), eq("corr-1"));

        assertThatThrownBy(() -> service.upload(command(null))).isInstanceOf(EventPublishException.class);

        verify(repository).deleteById("doc-1");
        verify(storage).delete("/data/t-1/doc-1");
    }

    @Test
    void rejectsEmptyFile() {
        var empty = new UploadDocumentCommand("t-1", "a.xml", "application/xml", new byte[0], null, null);

        assertThatThrownBy(() -> service.upload(empty))
                .isInstanceOfSatisfying(
                        InvalidUploadException.class,
                        e -> assertThat(e.reason()).isEqualTo(InvalidUploadException.Reason.EMPTY_FILE));
    }

    @Test
    void rejectsUnsupportedContentType() {
        var exe = new UploadDocumentCommand("t-1", "a.exe", "application/octet-stream", CONTENT, null, null);

        assertThatThrownBy(() -> service.upload(exe))
                .isInstanceOfSatisfying(
                        InvalidUploadException.class,
                        e -> assertThat(e.reason()).isEqualTo(InvalidUploadException.Reason.UNSUPPORTED_MEDIA_TYPE));
    }

    @Test
    void rejectsMissingContentType() {
        var noType = new UploadDocumentCommand("t-1", "a", null, CONTENT, null, null);

        assertThatThrownBy(() -> service.upload(noType)).isInstanceOf(InvalidUploadException.class);
    }

    @Test
    void getReturnsDocumentOfSameTenant() {
        when(repository.findById("old")).thenReturn(Optional.of(existing()));

        assertThat(service.get("t-1", "old").id()).isEqualTo("old");
    }

    @Test
    void getHidesDocumentOfOtherTenant() {
        when(repository.findById("old")).thenReturn(Optional.of(existing()));

        assertThatThrownBy(() -> service.get("t-2", "old")).isInstanceOf(DocumentNotFoundException.class);
    }

    @Test
    void publicConstructorGeneratesUuidIds() {
        var real = new DocumentService(repository, storage, publisher, Set.of("application/xml"), Clock.systemUTC());
        when(storage.store(anyString(), anyString(), any())).thenReturn("/p");
        when(repository.findBySha256("t-1", SHA)).thenReturn(Optional.empty());

        assertThat(real.upload(command(null)).documentId()).hasSize(36);
    }

    private static UploadDocumentCommand command(String idempotencyKey) {
        return new UploadDocumentCommand("t-1", "invoice.xml", "application/xml", CONTENT, idempotencyKey, "corr-1");
    }

    private static Document existing() {
        return Document.received("old", "t-1", "invoice.xml", "application/xml", 10, SHA, "/p", "key-1", NOW);
    }
}
