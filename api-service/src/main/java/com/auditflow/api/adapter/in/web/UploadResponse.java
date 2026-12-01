package com.auditflow.api.adapter.in.web;

import com.auditflow.api.application.port.in.UploadResult;

/** Body of {@code 202 Accepted} for an upload. */
public record UploadResponse(String documentId, String status, boolean duplicate) {

    static UploadResponse from(UploadResult result) {
        return new UploadResponse(result.documentId(), result.status().name(), result.duplicate());
    }
}
