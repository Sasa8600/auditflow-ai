package com.auditflow.api.adapter.out.llm.audit;

import com.auditflow.api.adapter.out.llm.guardrail.GuardrailProperties;
import com.auditflow.api.application.port.out.AuditTrail;
import java.time.Clock;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ChatClientCustomizer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Adds {@link AuditAdvisor} to every {@link ChatClient.Builder} Spring creates. */
@Component
class AuditCustomizer implements ChatClientCustomizer {

    private final AuditAdvisor advisor;

    AuditCustomizer(
            AuditTrail trail,
            GuardrailProperties guardrails,
            Clock clock,
            @Value("${spring.ai.model.chat:ollama}") String provider) {
        this.advisor = new AuditAdvisor(trail, provider, guardrails.blockedResponse(), clock);
    }

    @Override
    public void customize(ChatClient.Builder builder) {
        builder.defaultAdvisors(advisor);
    }
}
