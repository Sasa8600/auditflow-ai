package com.auditflow.api.application.port.out;

import com.auditflow.api.domain.search.GroundedAnswer;

/** Retrieval-augmented generation: retrieve chunks for the question, answer only from them. */
public interface GroundedAnswerPort {

    GroundedAnswer answer(String tenantId, String question);
}
