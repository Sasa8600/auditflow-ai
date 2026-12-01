package com.auditflow.api.application;

/** Unknown conversation, or one that belongs to another tenant. */
public class ConversationNotFoundException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public ConversationNotFoundException(String conversationId) {
        super("Conversation " + conversationId + " not found");
    }
}
