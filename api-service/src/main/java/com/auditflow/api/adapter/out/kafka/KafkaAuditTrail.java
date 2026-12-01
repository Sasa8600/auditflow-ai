package com.auditflow.api.adapter.out.kafka;

import com.auditflow.api.application.port.out.AuditTrail;
import com.auditflow.api.domain.audit.AuditRecord;
import com.auditflow.common.event.AiAuditV1;
import com.auditflow.common.event.EventCodec;
import com.auditflow.common.event.EventEnvelope;
import com.auditflow.common.event.Topics;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/**
 * Publishes {@code ai.audit.events}, keyed by tenant (per-tenant ordering). Asynchronous on
 * purpose: the user's answer never waits for the audit write; a send failure is logged.
 */
@Component
class KafkaAuditTrail implements AuditTrail {

    private static final Logger log = LoggerFactory.getLogger(KafkaAuditTrail.class);

    private final KafkaTemplate<String, String> kafka;
    private final EventCodec codec;

    KafkaAuditTrail(KafkaTemplate<String, String> kafka, EventCodec codec) {
        this.kafka = kafka;
        this.codec = codec;
    }

    @Override
    public void record(AuditRecord r) {
        var payload = new AiAuditV1(
                r.operation(),
                r.conversationId(),
                r.agent(),
                r.provider(),
                r.model(),
                r.promptSha256(),
                r.promptTokens(),
                r.completionTokens(),
                r.latencyMs(),
                r.outcome().name(),
                r.piiRedactions(),
                r.cacheHit(),
                r.citedChunkIds());
        var envelope = new EventEnvelope<>(
                r.id(),
                AiAuditV1.EVENT_TYPE,
                AiAuditV1.VERSION,
                r.occurredAt(),
                r.tenantId(),
                r.correlationId(),
                payload);
        kafka.send(new ProducerRecord<>(Topics.AI_AUDIT_EVENTS, r.tenantId(), codec.encode(envelope)))
                .whenComplete((result, error) -> {
                    if (error != null) {
                        log.warn("ai.audit.events not acknowledged for {}: {}", r.id(), error.getMessage());
                    }
                });
    }
}
