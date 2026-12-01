package com.auditflow.worker.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.auditflow.common.event.DocExtractedV1;
import com.auditflow.common.event.DocIngestedV1;
import com.auditflow.common.event.EventEnvelope;
import com.auditflow.worker.application.port.in.ProcessIngestedDocumentUseCase.Outcome;
import com.auditflow.worker.application.port.out.DocumentStatusUpdater;
import com.auditflow.worker.application.port.out.ExtractionEventPublisher;
import com.auditflow.worker.application.port.out.InvoiceExtractor;
import com.auditflow.worker.application.port.out.InvoiceStore;
import com.auditflow.worker.application.port.out.ProcessingStepStore;
import com.auditflow.worker.application.port.out.RawFileReader;
import com.auditflow.worker.domain.ProcessingStep;
import com.auditflow.worker.domain.StepStatus;
import com.auditflow.worker.domain.invoice.Invoice;
import com.auditflow.worker.domain.invoice.Party;
import jakarta.validation.Validation;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class IngestedDocumentProcessorTest {

    private static final byte[] CONTENT = "<FatturaElettronica/>".getBytes(StandardCharsets.UTF_8);
    private static final ProcessingStep VALIDATE = ProcessingStep.VALIDATE;
    private static final ProcessingStep EXTRACT = ProcessingStep.EXTRACT;

    @Mock
    private ProcessingStepStore steps;

    @Mock
    private DocumentStatusUpdater documents;

    @Mock
    private RawFileReader files;

    @Mock
    private InvoiceExtractor extractor;

    @Mock
    private InvoiceStore invoices;

    @Mock
    private ExtractionEventPublisher events;

    private IngestedDocumentProcessor processor;

    @BeforeEach
    void setUp() {
        var validator =
                new InvoiceValidator(Validation.buildDefaultValidatorFactory().getValidator(), Clock.systemUTC());
        var extraction = new InvoiceExtractionService(List.of(extractor), validator);
        processor = new IngestedDocumentProcessor(steps, documents, files, extraction, invoices, events);
        lenient().when(extractor.supports(any())).thenReturn(true);
        lenient().when(invoices.save(any(), any(), any(), anyList())).thenReturn("doc-1");
    }

    @Test
    void validatesExtractsStoresAndPublishes() {
        when(steps.status("doc-1", EXTRACT)).thenReturn(Optional.empty());
        when(steps.status("doc-1", VALIDATE)).thenReturn(Optional.empty());
        when(files.read("/p")).thenReturn(CONTENT);
        when(extractor.extract(any())).thenReturn(InvoiceValidatorTest.valid());

        assertThat(processor.process(event(IngestedDocumentProcessor.sha256(CONTENT))))
                .isEqualTo(Outcome.EXTRACTED);

        var order = inOrder(steps, documents, invoices, events);
        order.verify(steps).startAttempt("doc-1", VALIDATE);
        order.verify(steps).markDone("doc-1", VALIDATE);
        order.verify(documents).markValidated("doc-1");
        order.verify(steps).startAttempt("doc-1", EXTRACT);
        order.verify(invoices).save(eq("t-1"), eq("doc-1"), any(Invoice.class), eq(List.of()));
        order.verify(events).publishExtracted(eq("t-1"), eq("corr-1"), any(DocExtractedV1.class));
        order.verify(steps).markDone("doc-1", EXTRACT);
        order.verify(documents).markExtracted("doc-1");
    }

    @Test
    void publishedEventCountsFindingsAndCarriesAdjustedConfidence() {
        when(steps.status("doc-1", EXTRACT)).thenReturn(Optional.empty());
        when(steps.status("doc-1", VALIDATE)).thenReturn(Optional.of(StepStatus.DONE));
        when(files.read("/p")).thenReturn(CONTENT);
        Invoice bad = InvoiceValidatorTest.valid();
        bad = new Invoice(
                bad.invoiceNumber(),
                bad.documentType(),
                bad.issueDate(),
                bad.currency(),
                new Party("X", "01234567890", null, "IT"),
                bad.customer(),
                bad.lines(),
                bad.totalNet(),
                bad.totalVat(),
                bad.totalGross(),
                bad.source(),
                1.0);
        when(extractor.extract(any())).thenReturn(bad);
        var payload = ArgumentCaptor.forClass(DocExtractedV1.class);

        processor.process(event("ignored-when-validated"));

        verify(steps, never()).startAttempt("doc-1", VALIDATE);
        verify(events).publishExtracted(eq("t-1"), eq("corr-1"), payload.capture());
        assertThat(payload.getValue().findings()).isEqualTo(1);
        assertThat(payload.getValue().highFindings()).isEqualTo(1);
        assertThat(payload.getValue().confidence()).isEqualTo(0.8);
        assertThat(payload.getValue().source()).isEqualTo("FATTURAPA_XML");
    }

    @Test
    void skipsWhenExtractionAlreadyDone() {
        when(steps.status("doc-1", EXTRACT)).thenReturn(Optional.of(StepStatus.DONE));

        assertThat(processor.process(event("any"))).isEqualTo(Outcome.ALREADY_DONE);

        verify(steps, never()).startAttempt(any(), any());
        verifyNoInteractions(files, documents, invoices, events);
    }

    @Test
    void failsOnChecksumMismatchBeforeExtraction() {
        when(steps.status("doc-1", EXTRACT)).thenReturn(Optional.empty());
        when(steps.status("doc-1", VALIDATE)).thenReturn(Optional.empty());
        when(files.read("/p")).thenReturn(CONTENT);

        assertThatThrownBy(() -> processor.process(event("deadbeef")))
                .isInstanceOf(ChecksumMismatchException.class)
                .hasMessageContaining("doc-1");
        verify(steps, never()).markDone(any(), any());
        verify(extractor, never()).extract(any());
    }

    @Test
    void publishFailureLeavesExtractStepOpenForRetry() {
        when(steps.status("doc-1", EXTRACT)).thenReturn(Optional.empty());
        when(steps.status("doc-1", VALIDATE)).thenReturn(Optional.of(StepStatus.DONE));
        when(files.read("/p")).thenReturn(CONTENT);
        when(extractor.extract(any())).thenReturn(InvoiceValidatorTest.valid());
        doThrow(new IllegalStateException("no ack")).when(events).publishExtracted(anyString(), anyString(), any());

        assertThatThrownBy(() -> processor.process(event("x"))).isInstanceOf(IllegalStateException.class);
        verify(steps, never()).markDone("doc-1", EXTRACT);
        verify(documents, never()).markExtracted(any());
    }

    @Test
    void unsupportedTypeIsRejected() {
        when(steps.status("doc-1", EXTRACT)).thenReturn(Optional.empty());
        when(steps.status("doc-1", VALIDATE)).thenReturn(Optional.of(StepStatus.DONE));
        when(files.read("/p")).thenReturn(CONTENT);
        when(extractor.supports(any())).thenReturn(false);

        assertThatThrownBy(() -> processor.process(event("x")))
                .isInstanceOf(UnsupportedDocumentException.class)
                .hasMessageContaining("application/xml");
    }

    @Test
    void propagatesMissingFile() {
        when(steps.status("doc-1", EXTRACT)).thenReturn(Optional.empty());
        when(files.read("/p")).thenThrow(new RawFileMissingException("missing", null));

        assertThatThrownBy(() -> processor.process(event("x"))).isInstanceOf(RawFileMissingException.class);
    }

    private static EventEnvelope<DocIngestedV1> event(String sha256) {
        return EventEnvelope.of(
                "doc.ingested",
                1,
                "t-1",
                "corr-1",
                new DocIngestedV1("doc-1", "a.xml", "application/xml", CONTENT.length, sha256, "/p"));
    }
}
