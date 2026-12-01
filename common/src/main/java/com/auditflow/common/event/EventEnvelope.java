package com.auditflow.common.event;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Common envelope for every Kafka event (see docs/events.md).
 *
 * @param eventId unique id of this event, used for de-duplication
 * @param eventType topic-style name, e.g. {@code doc.ingested}
 * @param version payload schema version; breaking changes bump it
 * @param occurredAt when the fact happened
 * @param tenantId owning tenant
 * @param correlationId id that ties the event to the originating request
 * @param payload versioned payload record
 * @param <T> payload type
 */
public record EventEnvelope<T>(
        String eventId,
        String eventType,
        int version,
        Instant occurredAt,
        String tenantId,
        String correlationId,
        T payload) {

    public EventEnvelope {
        Objects.requireNonNull(eventId, "eventId");
        Objects.requireNonNull(eventType, "eventType");
        Objects.requireNonNull(occurredAt, "occurredAt");
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(payload, "payload");
        if (version < 1) {
            throw new IllegalArgumentException("version must be >= 1");
        }
    }

    /** Creates a new envelope with a random event id and the current time. */
    public static <T> EventEnvelope<T> of(
            String eventType, int version, String tenantId, String correlationId, T payload) {
        return new EventEnvelope<>(
                UUID.randomUUID().toString(), eventType, version, Instant.now(), tenantId, correlationId, payload);
    }
}
