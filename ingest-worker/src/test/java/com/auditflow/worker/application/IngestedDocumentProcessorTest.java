package com.auditflow.worker.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.auditflow.common.event.DocIngestedV1;
import com.auditflow.common.event.EventEnvelope;
import com.auditflow.worker.application.port.in.ProcessIngestedDocumentUseCase.Outcome;
import com.auditflow.worker.application.port.out.DocumentStatusUpdater;
import com.auditflow.worker.application.port.out.ProcessingStepStore;
import com.auditflow.worker.application.port.out.RawFileReader;
import com.auditflow.worker.domain.ProcessingStep;
import com.auditflow.worker.domain.StepStatus;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class IngestedDocumentProcessorTest {

    private static final byte[] CONTENT = "<FatturaElettronica/>".getBytes(StandardCharsets.UTF_8);
    private static final ProcessingStep STEP = ProcessingStep.VALIDATE;

    @Mock
    private ProcessingStepStore steps;

    @Mock
    private DocumentStatusUpdater documents;

    @Mock
    private RawFileReader files;

    private IngestedDocumentProcessor processor;

    @BeforeEach
    void setUp() {
        processor = new IngestedDocumentProcessor(steps, documents, files);
    }

    @Test
    void validatesMatchingChecksum() {
        when(steps.status("doc-1", STEP)).thenReturn(Optional.empty());
        when(files.read("/p")).thenReturn(CONTENT);

        assertThat(processor.process(event(IngestedDocumentProcessor.sha256(CONTENT))))
                .isEqualTo(Outcome.VALIDATED);

        verify(steps).startAttempt("doc-1", STEP);
        verify(steps).markDone("doc-1", STEP);
        verify(documents).markValidated("doc-1");
    }

    @Test
    void skipsWhenStepAlreadyDone() {
        when(steps.status("doc-1", STEP)).thenReturn(Optional.of(StepStatus.DONE));

        assertThat(processor.process(event("any"))).isEqualTo(Outcome.ALREADY_DONE);

        verify(steps, never()).startAttempt(any(), any());
        verifyNoInteractions(files, documents);
    }

    @Test
    void retriesAfterEarlierFailure() {
        when(steps.status("doc-1", STEP)).thenReturn(Optional.of(StepStatus.IN_PROGRESS));
        when(files.read("/p")).thenReturn(CONTENT);

        assertThat(processor.process(event(IngestedDocumentProcessor.sha256(CONTENT))))
                .isEqualTo(Outcome.VALIDATED);
    }

    @Test
    void failsOnChecksumMismatch() {
        when(steps.status("doc-1", STEP)).thenReturn(Optional.empty());
        when(files.read("/p")).thenReturn(CONTENT);

        assertThatThrownBy(() -> processor.process(event("deadbeef")))
                .isInstanceOf(ChecksumMismatchException.class)
                .hasMessageContaining("doc-1");
        verify(steps, never()).markDone(any(), any());
    }

    @Test
    void propagatesMissingFile() {
        when(steps.status("doc-1", STEP)).thenReturn(Optional.empty());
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
