package com.auditflow.worker.adapter.in.kafka;

import com.auditflow.common.event.DocExtractedV1;
import com.auditflow.common.event.EventCodec;
import com.auditflow.common.event.Topics;
import com.auditflow.worker.application.port.in.IndexExtractedDocumentUseCase;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Consumes {@code doc.extracted} in its own consumer group (indexer): a slow embedding model never
 * blocks extraction, and the index can be rebuilt by resetting this group's offsets.
 */
@Component
class DocExtractedListener {

    private final EventCodec codec;
    private final IndexExtractedDocumentUseCase useCase;

    DocExtractedListener(EventCodec codec, IndexExtractedDocumentUseCase useCase) {
        this.codec = codec;
        this.useCase = useCase;
    }

    @KafkaListener(topics = Topics.DOC_EXTRACTED, groupId = "${auditflow.indexing.group-id:ingest-worker-indexer}")
    void onMessage(ConsumerRecord<String, String> record) {
        var event = codec.decode(record.value(), DocExtractedV1.class);
        try {
            if (event.correlationId() != null) {
                MDC.put(DocIngestedListener.MDC_CORRELATION_ID, event.correlationId());
            }
            MDC.put(DocIngestedListener.MDC_DOCUMENT_ID, event.payload().documentId());
            useCase.index(event);
        } finally {
            MDC.remove(DocIngestedListener.MDC_CORRELATION_ID);
            MDC.remove(DocIngestedListener.MDC_DOCUMENT_ID);
        }
    }
}
