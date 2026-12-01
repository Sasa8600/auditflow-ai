package com.auditflow.worker.adapter.out.kafka;

import com.auditflow.common.event.DocChunkedV1;
import com.auditflow.common.event.DocExtractedV1;
import com.auditflow.common.event.EventCodec;
import com.auditflow.common.event.EventEnvelope;
import com.auditflow.common.event.Topics;
import com.auditflow.worker.application.port.out.ExtractionEventPublisher;
import com.auditflow.worker.application.port.out.IndexingEventPublisher;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/**
 * Publishes pipeline events ({@code doc.extracted}, {@code doc.chunked}) as JSON envelopes keyed by
 * document id, waiting for the broker ack.
 */
@Component
class KafkaPipelineEventPublisher implements ExtractionEventPublisher, IndexingEventPublisher {

    private final KafkaTemplate<String, String> kafka;
    private final EventCodec codec;
    private final Duration sendTimeout;

    KafkaPipelineEventPublisher(
            KafkaTemplate<String, String> kafka,
            EventCodec codec,
            @Value("${auditflow.kafka.send-timeout:5s}") Duration sendTimeout) {
        this.kafka = kafka;
        this.codec = codec;
        this.sendTimeout = sendTimeout;
    }

    @Override
    public void publishExtracted(String tenantId, String correlationId, DocExtractedV1 payload) {
        send(
                Topics.DOC_EXTRACTED,
                payload.documentId(),
                EventEnvelope.of(DocExtractedV1.EVENT_TYPE, DocExtractedV1.VERSION, tenantId, correlationId, payload));
    }

    @Override
    public void publishChunked(String tenantId, String correlationId, DocChunkedV1 payload) {
        send(
                Topics.DOC_CHUNKED,
                payload.documentId(),
                EventEnvelope.of(DocChunkedV1.EVENT_TYPE, DocChunkedV1.VERSION, tenantId, correlationId, payload));
    }

    private void send(String topic, String documentId, EventEnvelope<?> envelope) {
        var record = new ProducerRecord<>(topic, documentId, codec.encode(envelope));
        if (envelope.correlationId() != null) {
            record.headers()
                    .add(Topics.HEADER_CORRELATION_ID, envelope.correlationId().getBytes(StandardCharsets.UTF_8));
        }
        try {
            kafka.send(record).get(sendTimeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while publishing " + topic, e);
        } catch (ExecutionException | TimeoutException e) {
            // Retryable: the step is not DONE, so the retry redoes the idempotent work and re-publishes.
            throw new IllegalStateException("Kafka did not acknowledge " + topic + " for " + documentId, e);
        }
    }
}
