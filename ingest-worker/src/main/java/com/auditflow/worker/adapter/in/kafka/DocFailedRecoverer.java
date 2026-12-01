package com.auditflow.worker.adapter.in.kafka;

import com.auditflow.common.event.DocFailedV1;
import com.auditflow.common.event.EventCodec;
import com.auditflow.common.event.EventEnvelope;
import com.auditflow.common.event.InvalidEventException;
import com.auditflow.common.event.Topics;
import com.auditflow.worker.application.port.out.DocumentStatusUpdater;
import com.auditflow.worker.application.port.out.ProcessingStepStore;
import com.auditflow.worker.domain.ProcessingStep;
import com.auditflow.worker.domain.StepStatus;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.header.Header;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.ConsumerRecordRecoverer;
import org.springframework.kafka.listener.ListenerExecutionFailedException;

/**
 * Last stop after retries: marks the document FAILED and publishes a typed {@code doc.failed}
 * event (instead of a raw copy of the record) so the UI and ops can act on it.
 */
public class DocFailedRecoverer implements ConsumerRecordRecoverer {

    static final String UNKNOWN = "unknown";

    private static final Logger log = LoggerFactory.getLogger(DocFailedRecoverer.class);

    private final KafkaTemplate<String, String> kafka;
    private final EventCodec codec;
    private final ProcessingStepStore steps;
    private final DocumentStatusUpdater documents;
    private final Duration sendTimeout;

    public DocFailedRecoverer(
            KafkaTemplate<String, String> kafka,
            EventCodec codec,
            ProcessingStepStore steps,
            DocumentStatusUpdater documents,
            Duration sendTimeout) {
        this.kafka = kafka;
        this.codec = codec;
        this.steps = steps;
        this.documents = documents;
        this.sendTimeout = sendTimeout;
    }

    @Override
    public void accept(ConsumerRecord<?, ?> record, Exception exception) {
        Throwable cause = rootCause(exception);
        String documentId = record.key() == null ? UNKNOWN : record.key().toString();
        String message = String.valueOf(cause.getMessage());
        int attempts = 1;
        ProcessingStep step = ProcessingStep.VALIDATE;

        if (!UNKNOWN.equals(documentId)) {
            step = failedStep(record.topic(), documentId);
            attempts = Math.max(1, steps.attempts(documentId, step));
            steps.markFailed(documentId, step, message);
            documents.markFailed(documentId);
        }

        var payload = new DocFailedV1(
                documentId,
                step.name(),
                attempts,
                cause.getClass().getSimpleName(),
                message,
                record.topic(),
                record.partition(),
                record.offset());
        String correlationId = header(record, Topics.HEADER_CORRELATION_ID);
        var envelope =
                EventEnvelope.of(DocFailedV1.EVENT_TYPE, DocFailedV1.VERSION, tenantOf(record), correlationId, payload);
        var out = new ProducerRecord<>(Topics.DOC_FAILED, documentId, codec.encode(envelope));
        if (correlationId != null) {
            out.headers().add(Topics.HEADER_CORRELATION_ID, correlationId.getBytes(StandardCharsets.UTF_8));
        }

        log.error(
                "Document {} sent to {} at step {} after {} attempt(s): {}",
                documentId,
                Topics.DOC_FAILED,
                step,
                attempts,
                payload.errorType());
        try {
            kafka.send(out).get(sendTimeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while publishing doc.failed", e);
        } catch (ExecutionException | TimeoutException e) {
            // Rethrow so the error handler seeks back and the record is not lost.
            throw new IllegalStateException("Could not publish doc.failed for " + documentId, e);
        }
    }

    /**
     * {@code doc.extracted} is only consumed by the indexer. On {@code doc.ingested} the pipeline runs
     * VALIDATE then EXTRACT: once VALIDATE is done, EXTRACT is what failed.
     */
    private ProcessingStep failedStep(String topic, String documentId) {
        if (Topics.DOC_EXTRACTED.equals(topic)) {
            return ProcessingStep.INDEX;
        }
        boolean validated = steps.status(documentId, ProcessingStep.VALIDATE)
                .filter(StepStatus.DONE::equals)
                .isPresent();
        return validated ? ProcessingStep.EXTRACT : ProcessingStep.VALIDATE;
    }

    private String tenantOf(ConsumerRecord<?, ?> record) {
        if (record.value() instanceof String json) {
            try {
                // Any payload type: only the envelope's tenant is needed.
                return codec.decode(json, Object.class).tenantId();
            } catch (InvalidEventException e) {
                return UNKNOWN;
            }
        }
        return UNKNOWN;
    }

    private static Throwable rootCause(Exception exception) {
        Throwable t = exception;
        while (t instanceof ListenerExecutionFailedException && t.getCause() != null) {
            t = t.getCause();
        }
        return t;
    }

    private static String header(ConsumerRecord<?, ?> record, String name) {
        Header header = record.headers().lastHeader(name);
        return header == null ? null : new String(header.value(), StandardCharsets.UTF_8);
    }
}
