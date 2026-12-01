package com.auditflow.api.application.port.in;

import java.util.Objects;

/**
 * Input for {@link UploadDocumentUseCase}.
 *
 * @param idempotencyKey optional, from the {@code Idempotency-Key} header
 * @param correlationId request correlation id, propagated to Kafka
 */
public record UploadDocumentCommand(
        String tenantId,
        String fileName,
        String contentType,
        byte[] content,
        String idempotencyKey,
        String correlationId) {

    public UploadDocumentCommand {
        Objects.requireNonNull(tenantId, "tenantId");
        Objects.requireNonNull(content, "content");
    }
}
