package com.auditflow.api.application.port.in;

import com.auditflow.api.domain.DocumentStatus;

/**
 * Outcome of an upload.
 *
 * @param duplicate {@code true} when an earlier upload (same idempotency key or same content) was returned
 */
public record UploadResult(String documentId, DocumentStatus status, boolean duplicate) {}
