package com.auditflow.api.application.port.out;

import com.auditflow.api.domain.chat.ChatMessage;
import java.util.List;

/** Messages kept in chat memory for a conversation. */
public interface ChatHistory {

    List<ChatMessage> messages(String conversationId);

    void delete(String conversationId);
}
