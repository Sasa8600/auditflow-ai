package com.auditflow.api.application.port.out;

import com.auditflow.api.domain.Document;

/** Publishes document lifecycle events. */
public interface DocumentEventPublisher {

    /**
     * Publishes {@code doc.ingested} and waits for the broker acknowledgement.
     *
     * @throws EventPublishException when the broker does not acknowledge in time
     */
    void publishIngested(Document document, String correlationId);
}
