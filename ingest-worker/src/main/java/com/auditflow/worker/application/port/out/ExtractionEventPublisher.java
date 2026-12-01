package com.auditflow.worker.application.port.out;

import com.auditflow.common.event.DocExtractedV1;

/** Publishes {@code doc.extracted}. Waits for the broker ack; throws when it does not come. */
public interface ExtractionEventPublisher {

    void publishExtracted(String tenantId, String correlationId, DocExtractedV1 payload);
}
