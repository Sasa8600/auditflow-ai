package com.auditflow.api.application.port.out;

/** Conversation ownership ({@code conversations}): which tenant a conversation id belongs to. */
public interface ConversationStore {

    /** Creates a conversation for the tenant and returns its id. */
    String create(String tenantId, String title);

    boolean exists(String tenantId, String conversationId);

    void touch(String conversationId);

    void delete(String conversationId);
}
