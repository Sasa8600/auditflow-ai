package com.auditflow.worker.application.port.out;

import com.auditflow.common.event.DocChunkedV1;

/** Publishes {@code doc.chunked}. */
public interface IndexingEventPublisher {

    void publishChunked(String tenantId, String correlationId, DocChunkedV1 payload);
}
