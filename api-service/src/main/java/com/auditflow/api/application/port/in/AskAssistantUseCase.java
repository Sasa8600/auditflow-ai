package com.auditflow.api.application.port.in;

import com.auditflow.api.application.port.out.LlmReply;

/** Minimal assistant call, used to prove the configured LLM provider works end to end. */
public interface AskAssistantUseCase {

    LlmReply ask(String message);
}
