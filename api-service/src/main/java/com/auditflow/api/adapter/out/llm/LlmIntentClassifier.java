package com.auditflow.api.adapter.out.llm;

import com.auditflow.api.adapter.out.llm.audit.AuditAdvisor;
import com.auditflow.api.application.port.out.IntentClassifier;
import com.auditflow.api.domain.chat.AgentType;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

/** Routing with structured output: the model returns {@code {"agent": ..., "reason": ...}}. */
@Component
class LlmIntentClassifier implements IntentClassifier {

    private final ChatClient chatClient;

    LlmIntentClassifier(ChatClient.Builder builder, @Value("classpath:prompts/router.st") Resource system) {
        this.chatClient = builder.clone()
                .defaultSystem(system)
                .defaultOptions(ChatOptions.builder().temperature(0.0))
                .build();
    }

    @Override
    public AgentType classify(String message) {
        RouteDecision decision = chatClient
                .prompt()
                .user(message)
                .advisors(a -> a.param(AuditAdvisor.OPERATION, "router"))
                .call()
                .entity(RouteDecision.class);
        return decision == null ? null : decision.agent();
    }

    /** Structured-output DTO. */
    record RouteDecision(
            @JsonPropertyDescription("The agent that should answer")
            AgentType agent,

            @JsonPropertyDescription("One short sentence explaining the choice")
            String reason) {}
}
