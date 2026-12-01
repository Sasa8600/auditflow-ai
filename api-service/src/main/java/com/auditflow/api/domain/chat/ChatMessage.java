package com.auditflow.api.domain.chat;

/**
 * One message of a conversation as stored in chat memory.
 *
 * @param role {@code USER} or {@code ASSISTANT}
 * @param content message text
 */
public record ChatMessage(String role, String content) {}
