package com.auditflow.api.application;

import com.auditflow.api.application.port.in.AskAssistantUseCase;
import com.auditflow.api.application.port.out.LlmPort;
import com.auditflow.api.application.port.out.LlmReply;

/** P1 hello-world assistant. Agents, RAG and advisors arrive in later phases. */
public class AssistantService implements AskAssistantUseCase {

    static final String SYSTEM_PROMPT = "You are AuditFlow, an assistant for invoices and compliance documents. "
            + "Answer briefly. Reply in the language of the question (English or Italian).";

    private final LlmPort llm;

    public AssistantService(LlmPort llm) {
        this.llm = llm;
    }

    @Override
    public LlmReply ask(String message) {
        if (message == null || message.isBlank()) {
            throw new IllegalArgumentException("message must not be blank");
        }
        return llm.complete(SYSTEM_PROMPT, message.strip());
    }
}
