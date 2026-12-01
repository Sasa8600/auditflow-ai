package com.auditflow.api.adapter.in.kafka;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.auditflow.api.application.port.in.AuditUseCase;
import com.auditflow.api.domain.audit.AuditRecord;
import com.auditflow.api.domain.audit.AuditRecord.Outcome;
import com.auditflow.common.event.AiAuditV1;
import com.auditflow.common.event.EventCodec;
import com.auditflow.common.event.EventEnvelope;
import com.auditflow.common.event.Topics;
import java.util.List;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.json.JsonMapper;

class AuditEventListenerTest {

    private final EventCodec codec = new EventCodec(JsonMapper.builder().build());
    private final AuditUseCase audit = mock(AuditUseCase.class);
    private final AuditEventListener listener = new AuditEventListener(codec, audit);

    @Test
    void storesDecodedEvent() {
        var payload = new AiAuditV1(
                "ask", null, null, "ollama", "qwen3:8b", "h", 10, 2, 300, "BLOCKED", 0, false, List.of("c-1"));
        var envelope = EventEnvelope.of(AiAuditV1.EVENT_TYPE, 1, "t-1", "corr-1", payload);

        listener.onMessage(record(codec.encode(envelope)));

        var stored = ArgumentCaptor.forClass(AuditRecord.class);
        verify(audit).store(stored.capture());
        assertThat(stored.getValue().id()).isEqualTo(envelope.eventId());
        assertThat(stored.getValue().tenantId()).isEqualTo("t-1");
        assertThat(stored.getValue().outcome()).isEqualTo(Outcome.BLOCKED);
        assertThat(stored.getValue().citedChunkIds()).containsExactly("c-1");
    }

    @Test
    void skipsMalformedEvents() {
        listener.onMessage(record("{not json"));
        var unknownOutcome = EventEnvelope.of(
                AiAuditV1.EVENT_TYPE,
                1,
                "t-1",
                null,
                new AiAuditV1("ask", null, null, "ollama", null, "h", null, null, 0, "MAYBE", 0, false, null));
        listener.onMessage(record(codec.encode(unknownOutcome)));

        verify(audit, never()).store(any());
    }

    private static ConsumerRecord<String, String> record(String value) {
        return new ConsumerRecord<>(Topics.AI_AUDIT_EVENTS, 0, 0L, "t-1", value);
    }
}
