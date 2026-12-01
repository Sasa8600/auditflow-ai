package com.auditflow.common.event;

import tools.jackson.databind.JavaType;
import tools.jackson.databind.json.JsonMapper;

/**
 * Serialises event envelopes to JSON and back. Events travel as JSON strings so the contract is
 * explicit and independent of any Java type headers.
 */
public final class EventCodec {

    private final JsonMapper jsonMapper;

    public EventCodec(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    public String encode(EventEnvelope<?> envelope) {
        return jsonMapper.writeValueAsString(envelope);
    }

    /**
     * Parses an envelope and its payload.
     *
     * @throws InvalidEventException when the JSON is malformed or does not match the payload type
     */
    public <T> EventEnvelope<T> decode(String json, Class<T> payloadType) {
        JavaType type = jsonMapper.getTypeFactory().constructParametricType(EventEnvelope.class, payloadType);
        try {
            EventEnvelope<T> envelope = jsonMapper.readValue(json, type);
            if (envelope == null) {
                throw new InvalidEventException("Empty event", null);
            }
            return envelope;
        } catch (RuntimeException e) {
            if (e instanceof InvalidEventException invalid) {
                throw invalid;
            }
            throw new InvalidEventException("Cannot parse event as " + payloadType.getSimpleName(), e);
        }
    }
}
