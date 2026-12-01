package com.auditflow.worker.adapter.out.kafka;

import com.auditflow.common.event.DocExtractedV1;
import com.auditflow.common.event.EventCodec;
import com.auditflow.common.event.EventEnvelope;
import com.auditflow.common.event.Topics;
import com.auditflow.worker.application.port.out.ExtractionEventPublisher;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/** Publishes {@code doc.extracted} as a JSON envelope keyed by document id, waiting for the ack. */
@Component
class KafkaExtractionEventPublisher implements ExtractionEventPublisher {

    private final KafkaTemplate<String, String> kafka;
    private final EventCodec codec;
    private final Duration sendTimeout;

    KafkaExtractionEventPublisher(
            KafkaTemplate<String, String> kafka,
            EventCodec codec,
            @Value("${auditflow.kafka.send-timeout:5s}") Duration sendTimeout) {
        this.kafka = kafka;
        this.codec = codec;
        this.sendTimeout = sendTimeout;
    }

    @Override
    public void publishExtracted(String tenantId, String correlationId, DocExtractedV1 payload) {
        var envelope =
                EventEnvelope.of(DocExtractedV1.EVENT_TYPE, DocExtractedV1.VERSION, tenantId, correlationId, payload);
        var record = new ProducerRecord<>(Topics.DOC_EXTRACTED, payload.documentId(), codec.encode(envelope));
        if (correlationId != null) {
            record.headers().add(Topics.HEADER_CORRELATION_ID, correlationId.getBytes(StandardCharsets.UTF_8));
        }
        try {
            kafka.send(record).get(sendTimeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while publishing doc.extracted", e);
        } catch (ExecutionException | TimeoutException e) {
            // Retryable: the step is not DONE, so the retry re-saves (idempotent) and re-publishes.
            throw new IllegalStateException("Kafka did not acknowledge doc.extracted for " + payload.documentId(), e);
        }
    }
}
