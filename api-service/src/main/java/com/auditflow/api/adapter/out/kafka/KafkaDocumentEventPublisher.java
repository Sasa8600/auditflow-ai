package com.auditflow.api.adapter.out.kafka;

import com.auditflow.api.application.port.out.DocumentEventPublisher;
import com.auditflow.api.application.port.out.EventPublishException;
import com.auditflow.api.domain.Document;
import com.auditflow.common.event.DocIngestedV1;
import com.auditflow.common.event.EventCodec;
import com.auditflow.common.event.EventEnvelope;
import com.auditflow.common.event.Topics;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/** Publishes {@code doc.ingested} as a JSON envelope, keyed by document id. */
@Component
class KafkaDocumentEventPublisher implements DocumentEventPublisher {

    private final KafkaTemplate<String, String> kafka;
    private final EventCodec codec;
    private final Duration sendTimeout;

    KafkaDocumentEventPublisher(
            KafkaTemplate<String, String> kafka,
            EventCodec codec,
            @Value("${auditflow.kafka.send-timeout:5s}") Duration sendTimeout) {
        this.kafka = kafka;
        this.codec = codec;
        this.sendTimeout = sendTimeout;
    }

    @Override
    public void publishIngested(Document document, String correlationId) {
        var payload = new DocIngestedV1(
                document.id(),
                document.fileName(),
                document.contentType(),
                document.sizeBytes(),
                document.sha256(),
                document.storagePath());
        var envelope = EventEnvelope.of(
                DocIngestedV1.EVENT_TYPE, DocIngestedV1.VERSION, document.tenantId(), correlationId, payload);

        var record = new ProducerRecord<>(Topics.DOC_INGESTED, document.id(), codec.encode(envelope));
        if (correlationId != null) {
            record.headers().add(Topics.HEADER_CORRELATION_ID, correlationId.getBytes(StandardCharsets.UTF_8));
        }
        try {
            kafka.send(record).get(sendTimeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new EventPublishException("Interrupted while publishing doc.ingested", e);
        } catch (ExecutionException | TimeoutException e) {
            throw new EventPublishException("Kafka did not acknowledge doc.ingested for " + document.id(), e);
        }
    }
}
