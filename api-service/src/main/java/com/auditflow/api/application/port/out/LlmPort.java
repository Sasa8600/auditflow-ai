package com.auditflow.api.application.port.out;

/** Port to the chat model. The adapter decides the provider from configuration only. */
public interface LlmPort {

    /**
     * @throws LlmUnavailableException when the model cannot be reached
     */
    LlmReply complete(String systemPrompt, String userMessage);
}
