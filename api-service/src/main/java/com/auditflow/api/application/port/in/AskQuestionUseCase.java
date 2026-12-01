package com.auditflow.api.application.port.in;

import com.auditflow.api.domain.search.GroundedAnswer;

/** Answers a question from the tenant's documents only, with citations (RAG). */
public interface AskQuestionUseCase {

    GroundedAnswer ask(String tenantId, String question);
}
