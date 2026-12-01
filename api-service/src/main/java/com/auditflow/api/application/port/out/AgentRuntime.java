package com.auditflow.api.application.port.out;

import com.auditflow.api.domain.chat.AgentType;
import com.auditflow.api.domain.chat.ChatEvent;
import reactor.core.publisher.Flux;

/** Runs one agent turn with memory and tools; emits tokens, tool calls and a final event. */
public interface AgentRuntime {

    Flux<ChatEvent> run(AgentType agent, String tenantId, String conversationId, String message);
}
