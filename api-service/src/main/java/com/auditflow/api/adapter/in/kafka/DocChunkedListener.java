package com.auditflow.api.adapter.in.kafka;

import com.auditflow.api.application.port.in.InvalidateAnswersUseCase;
import com.auditflow.common.event.DocChunkedV1;
import com.auditflow.common.event.EventCodec;
import com.auditflow.common.event.InvalidEventException;
import com.auditflow.common.event.Topics;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** A document became searchable: cached answers of that tenant may now be incomplete. */
@Component
class DocChunkedListener {

    private static final Logger log = LoggerFactory.getLogger(DocChunkedListener.class);

    private final EventCodec codec;
    private final InvalidateAnswersUseCase answers;

    DocChunkedListener(EventCodec codec, InvalidateAnswersUseCase answers) {
        this.codec = codec;
        this.answers = answers;
    }

    @KafkaListener(topics = Topics.DOC_CHUNKED, groupId = "${auditflow.cache.group-id:api-service-cache}")
    void onMessage(ConsumerRecord<String, String> record) {
        try {
            var event = codec.decode(record.value(), DocChunkedV1.class);
            answers.documentsChanged(event.tenantId());
        } catch (InvalidEventException e) {
            log.warn("Skipping malformed doc.chunked at offset {}: {}", record.offset(), e.getMessage());
        }
    }
}
