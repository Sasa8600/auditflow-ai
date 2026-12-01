package com.auditflow.api.adapter.in.kafka;

import com.auditflow.api.application.port.in.AuditUseCase;
import com.auditflow.api.domain.audit.AuditRecord;
import com.auditflow.api.domain.audit.AuditRecord.Outcome;
import com.auditflow.common.event.AiAuditV1;
import com.auditflow.common.event.EventCodec;
import com.auditflow.common.event.InvalidEventException;
import com.auditflow.common.event.Topics;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Audit sink: {@code ai.audit.events} → Mongo {@code ai_audit_events}. Idempotent (event id is
 * the document id), so redeliveries are harmless; a malformed event is logged and skipped.
 */
@Component
class AuditEventListener {

    private static final Logger log = LoggerFactory.getLogger(AuditEventListener.class);

    private final EventCodec codec;
    private final AuditUseCase audit;

    AuditEventListener(EventCodec codec, AuditUseCase audit) {
        this.codec = codec;
        this.audit = audit;
    }

    @KafkaListener(topics = Topics.AI_AUDIT_EVENTS, groupId = "${auditflow.audit.group-id:api-service-audit}")
    void onMessage(ConsumerRecord<String, String> record) {
        AuditRecord audited;
        try {
            var event = codec.decode(record.value(), AiAuditV1.class);
            var p = event.payload();
            audited = new AuditRecord(
                    event.eventId(),
                    event.occurredAt(),
                    event.tenantId(),
                    event.correlationId(),
                    p.operation(),
                    p.conversationId(),
                    p.agent(),
                    p.provider(),
                    p.model(),
                    p.promptSha256(),
                    p.promptTokens(),
                    p.completionTokens(),
                    p.latencyMs(),
                    Outcome.valueOf(String.valueOf(p.outcome())),
                    p.piiRedactions(),
                    p.cacheHit(),
                    p.citedChunkIds());
        } catch (InvalidEventException | IllegalArgumentException e) {
            log.warn("Skipping malformed audit event at offset {}: {}", record.offset(), e.getMessage());
            return;
        }
        audit.store(audited);
    }
}
