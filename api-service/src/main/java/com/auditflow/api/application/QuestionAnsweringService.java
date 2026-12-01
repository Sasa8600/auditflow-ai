package com.auditflow.api.application;

import com.auditflow.api.application.port.in.AskQuestionUseCase;
import com.auditflow.api.application.port.out.GroundedAnswerPort;
import com.auditflow.api.domain.search.GroundedAnswer;

/** Validates the question; retrieval and generation happen behind {@link GroundedAnswerPort}. */
public class QuestionAnsweringService implements AskQuestionUseCase {

    public static final int MAX_QUESTION_CHARS = 2000;

    private final GroundedAnswerPort rag;

    public QuestionAnsweringService(GroundedAnswerPort rag) {
        this.rag = rag;
    }

    @Override
    public GroundedAnswer ask(String tenantId, String question) {
        if (question == null || question.isBlank()) {
            throw new IllegalArgumentException("question must not be blank");
        }
        if (question.length() > MAX_QUESTION_CHARS) {
            throw new IllegalArgumentException("question must be at most " + MAX_QUESTION_CHARS + " characters");
        }
        return rag.answer(tenantId, question.strip());
    }
}
