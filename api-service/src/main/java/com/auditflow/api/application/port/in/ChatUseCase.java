package com.auditflow.api.application.port.in;

import com.auditflow.api.domain.chat.ChatEvent;
import com.auditflow.api.domain.chat.ChatMessage;
import java.util.List;
import reactor.core.publisher.Flux;

/** Multi-turn chat with routed agents, streamed as events. */
public interface ChatUseCase {

    /**
     * @param conversationId existing conversation of this tenant, or {@code null} to start one
     * @return events: {@code Started}, then tokens / tool calls, then {@code Completed} or {@code Failed}
     */
    Flux<ChatEvent> chat(String tenantId, String conversationId, String message);

    List<ChatMessage> history(String tenantId, String conversationId);

    void delete(String tenantId, String conversationId);
}
