package com.auditflow.api.adapter.out.llm;

import com.auditflow.api.application.port.out.ChatHistory;
import com.auditflow.api.domain.chat.ChatMessage;
import java.util.List;
import org.springframework.ai.chat.memory.ChatMemoryRepository;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.stereotype.Component;

/** Conversation history from Spring AI's {@link ChatMemoryRepository} (MongoDB {@code ai_chat_memory}). */
@Component
class SpringAiChatHistory implements ChatHistory {

    private final ChatMemoryRepository repository;

    SpringAiChatHistory(ChatMemoryRepository repository) {
        this.repository = repository;
    }

    @Override
    public List<ChatMessage> messages(String conversationId) {
        return repository.findByConversationId(conversationId).stream()
                .filter(m -> m.getMessageType() == MessageType.USER || m.getMessageType() == MessageType.ASSISTANT)
                .map(m -> new ChatMessage(m.getMessageType().name(), m.getText()))
                .toList();
    }

    @Override
    public void delete(String conversationId) {
        repository.deleteByConversationId(conversationId);
    }
}
