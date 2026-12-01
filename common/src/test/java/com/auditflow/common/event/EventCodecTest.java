package com.auditflow.common.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class EventCodecTest {

    private final EventCodec codec = new EventCodec(JsonMapper.builder().build());

    @Test
    void roundTripsEnvelopeWithPayload() {
        var payload = new DocIngestedV1("doc-1", "invoice.xml", "application/xml", 42, "abc", "/tmp/doc-1");
        var envelope = EventEnvelope.of(DocIngestedV1.EVENT_TYPE, DocIngestedV1.VERSION, "t-001", "corr-1", payload);

        String json = codec.encode(envelope);
        EventEnvelope<DocIngestedV1> decoded = codec.decode(json, DocIngestedV1.class);

        assertThat(json).contains("\"eventType\":\"doc.ingested\"").contains("\"version\":1");
        assertThat(decoded).isEqualTo(envelope);
        assertThat(decoded.payload().documentId()).isEqualTo("doc-1");
    }

    @Test
    void rejectsMalformedJson() {
        assertThatThrownBy(() -> codec.decode("{not-json", DocIngestedV1.class))
                .isInstanceOf(InvalidEventException.class)
                .hasMessageContaining("DocIngestedV1");
    }

    @Test
    void rejectsEnvelopeWithoutPayload() {
        String json = "{\"eventId\":\"e\",\"eventType\":\"doc.ingested\",\"version\":1,"
                + "\"occurredAt\":\"2026-12-01T08:00:00Z\",\"tenantId\":\"t\"}";

        assertThatThrownBy(() -> codec.decode(json, DocIngestedV1.class)).isInstanceOf(InvalidEventException.class);
    }

    @Test
    void rejectsLiteralNull() {
        assertThatThrownBy(() -> codec.decode("null", DocIngestedV1.class)).isInstanceOf(InvalidEventException.class);
    }

    @Test
    void envelopeRejectsInvalidVersion() {
        assertThatThrownBy(() -> EventEnvelope.of("doc.ingested", 0, "t", null, "x"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void failedPayloadCarriesSourceCoordinates() {
        var failed = new DocFailedV1("doc-1", "VALIDATE", 3, "ChecksumMismatch", "bad", "doc.ingested", 2, 17L);

        assertThat(failed.sourceOffset()).isEqualTo(17L);
        assertThat(DocFailedV1.EVENT_TYPE).isEqualTo(Topics.DOC_FAILED);
    }
}
