package com.auditflow.worker.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.auditflow.common.event.DocChunkedV1;
import com.auditflow.common.event.DocExtractedV1;
import com.auditflow.common.event.EventEnvelope;
import com.auditflow.worker.application.port.in.IndexExtractedDocumentUseCase.Outcome;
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
import com.auditflow.worker.domain.invoice.StoredInvoice;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DocumentIndexingServiceTest {

    private static final String ID = "doc-1";
    private static final ProcessingStep INDEX = ProcessingStep.INDEX;

    @Mock
    private ProcessingStepStore steps;

    @Mock
    private DocumentCatalog catalog;

    @Mock
    private InvoiceStore invoices;

    @Mock
    private RawFileReader files;

    @Mock
    private DocumentTextReader textReader;

    @Mock
    private ChunkIndex index;

    @Mock
    private IndexingEventPublisher events;

    @Mock
    private DocumentStatusUpdater documents;

    private DocumentIndexingService service;

    @BeforeEach
    void setUp() {
        service = new DocumentIndexingService(
                steps, catalog, invoices, files, textReader, new InvoiceTextRenderer(1000), index, events, documents);
    }

    @Test
    void indexesPdfWithTextLayerPublishesAndMarksIndexed() {
        when(steps.status(ID, INDEX)).thenReturn(Optional.empty());
        when(catalog.find(ID))
                .thenReturn(Optional.of(new StoredDocument(ID, "t-1", "f.pdf", "application/pdf", "/data/doc-1")));
        when(invoices.find(ID))
                .thenReturn(Optional.of(new StoredInvoice(InvoiceTextRendererTest.invoice(), List.of())));
        when(textReader.supports(any())).thenReturn(true);
        when(files.read("/data/doc-1")).thenReturn(new byte[] {1});
        when(textReader.read(any())).thenReturn("Payment within 30 days");
        when(index.replace(any())).thenReturn(new IndexResult(2, "nomic-embed-text", 768));

        assertThat(service.index(event())).isEqualTo(Outcome.INDEXED);

        var doc = ArgumentCaptor.forClass(IndexableDocument.class);
        verify(index).replace(doc.capture());
        assertThat(doc.getValue().tenantId()).isEqualTo("t-1");
        assertThat(doc.getValue().text()).contains("Invoice 2026/0042").contains("Payment within 30 days");
        assertThat(doc.getValue().metadata()).containsEntry("fileName", "f.pdf");

        var order = inOrder(steps, index, events, documents);
        order.verify(steps).startAttempt(ID, INDEX);
        order.verify(index).replace(any());
        order.verify(events).publishChunked("t-1", "corr-1", new DocChunkedV1(ID, 2, "nomic-embed-text", 768));
        order.verify(steps).markDone(ID, INDEX);
        order.verify(documents).markIndexed(ID);
    }

    @Test
    void xmlIsIndexedWithoutReadingTheFile() {
        when(steps.status(ID, INDEX)).thenReturn(Optional.of(StepStatus.FAILED));
        when(catalog.find(ID))
                .thenReturn(Optional.of(new StoredDocument(ID, "t-1", "f.xml", "application/xml", "/data/doc-1")));
        when(invoices.find(ID))
                .thenReturn(Optional.of(new StoredInvoice(InvoiceTextRendererTest.invoice(), List.of())));
        when(textReader.supports(any())).thenReturn(false);
        when(index.replace(any())).thenReturn(new IndexResult(1, "m", 768));

        assertThat(service.index(event())).isEqualTo(Outcome.INDEXED);
        verifyNoInteractions(files);
    }

    @Test
    void duplicateEventIsSkipped() {
        when(steps.status(ID, INDEX)).thenReturn(Optional.of(StepStatus.DONE));

        assertThat(service.index(event())).isEqualTo(Outcome.ALREADY_DONE);
        verifyNoInteractions(catalog, index, events, documents);
    }

    @Test
    void missingInvoiceIsNotRetryable() {
        when(steps.status(ID, INDEX)).thenReturn(Optional.empty());
        when(catalog.find(ID)).thenReturn(Optional.of(new StoredDocument(ID, "t-1", null, null, null)));
        when(invoices.find(ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.index(event())).isInstanceOf(IndexSourceMissingException.class);
        verifyNoInteractions(index, events);
    }

    @Test
    void missingDocumentIsNotRetryable() {
        when(steps.status(ID, INDEX)).thenReturn(Optional.empty());
        when(catalog.find(ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.index(event()))
                .isInstanceOf(IndexSourceMissingException.class)
                .hasMessageContaining(ID);
    }

    private static EventEnvelope<DocExtractedV1> event() {
        return EventEnvelope.of(
                DocExtractedV1.EVENT_TYPE, 1, "t-1", "corr-1", new DocExtractedV1(ID, ID, "FATTURAPA_XML", 1.0, 0, 0));
    }
}
