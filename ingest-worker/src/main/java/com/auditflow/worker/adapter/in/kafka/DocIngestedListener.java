package com.auditflow.worker.adapter.in.kafka;

import com.auditflow.common.event.DocIngestedV1;
import com.auditflow.common.event.EventCodec;
import com.auditflow.common.event.Topics;
import com.auditflow.worker.application.port.in.ProcessIngestedDocumentUseCase;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** Consumes {@code doc.ingested}. Failures are handled by the error handler (retry, then DLQ). */
@Component
class DocIngestedListener {

    static final String MDC_CORRELATION_ID = "correlationId";
    static final String MDC_DOCUMENT_ID = "documentId";

    private final EventCodec codec;
    private final ProcessIngestedDocumentUseCase useCase;

    DocIngestedListener(EventCodec codec, ProcessIngestedDocumentUseCase useCase) {
        this.codec = codec;
        this.useCase = useCase;
    }

    @KafkaListener(topics = Topics.DOC_INGESTED, groupId = "${auditflow.worker.group-id:ingest-worker}")
    void onMessage(ConsumerRecord<String, String> record) {
        var event = codec.decode(record.value(), DocIngestedV1.class);
        try {
            if (event.correlationId() != null) {
                MDC.put(MDC_CORRELATION_ID, event.correlationId());
            }
            MDC.put(MDC_DOCUMENT_ID, event.payload().documentId());
            useCase.process(event);
        } finally {
            MDC.remove(MDC_CORRELATION_ID);
            MDC.remove(MDC_DOCUMENT_ID);
        }
    }
}
