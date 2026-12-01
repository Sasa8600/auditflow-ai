package com.auditflow.api.application.port.in;

/** Stores a raw document and announces it on {@code doc.ingested}. */
public interface UploadDocumentUseCase {

    UploadResult upload(UploadDocumentCommand command);
}
