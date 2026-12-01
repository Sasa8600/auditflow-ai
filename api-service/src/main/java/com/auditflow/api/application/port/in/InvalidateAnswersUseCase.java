package com.auditflow.api.application.port.in;

/** Reacts to newly indexed documents ({@code doc.chunked}) so cached answers are not stale. */
public interface InvalidateAnswersUseCase {

    void documentsChanged(String tenantId);
}
