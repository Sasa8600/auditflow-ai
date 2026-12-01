package com.auditflow.api.adapter.out.llm;

import com.auditflow.api.adapter.out.llm.audit.AuditAdvisor;
import com.auditflow.api.application.port.out.LlmPort;
import com.auditflow.api.application.port.out.LlmReply;
import com.auditflow.api.application.port.out.LlmUnavailableException;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * {@link LlmPort} on Spring AI's {@link ChatClient}. Which model backs the client (Ollama or a
 * hosted provider) is decided only by {@code spring.ai.model.chat} in YAML; this class never names
 * a provider.
 */
@Component
class SpringAiLlmAdapter implements LlmPort {

    private final ChatClient chatClient;
    private final String provider;

    SpringAiLlmAdapter(ChatClient.Builder builder, @Value("${spring.ai.model.chat:ollama}") String provider) {
        this.chatClient = builder.build();
        this.provider = provider;
    }

    @Override
    public LlmReply complete(String systemPrompt, String userMessage) {
        long start = System.nanoTime();
        ChatResponse response;
        try {
            response = chatClient
                    .prompt()
                    .system(systemPrompt)
                    .user(userMessage)
                    .advisors(a -> a.param(AuditAdvisor.OPERATION, "assistant"))
                    .call()
                    .chatResponse();
        } catch (RuntimeException e) {
            throw new LlmUnavailableException("Chat model '" + provider + "' failed: " + e.getMessage(), e);
        }
        if (response == null || response.getResult() == null) {
            throw new LlmUnavailableException("Chat model '" + provider + "' returned no result", null);
        }
        long latencyMs = (System.nanoTime() - start) / 1_000_000;
        String model =
                response.getMetadata() == null ? null : response.getMetadata().getModel();
        return new LlmReply(response.getResult().getOutput().getText(), provider, model, latencyMs);
    }
}
