package com.auditflow.api.adapter.out.llm.guardrail;

import com.auditflow.api.domain.guardrail.PiiRedactor;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ChatClientCustomizer;
import org.springframework.ai.chat.client.advisor.SafeGuardAdvisor;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;

/**
 * Adds the guardrail advisors to every {@link ChatClient.Builder} Spring creates, so no adapter can
 * forget them: {@link SafeGuardAdvisor} first (refuses known prompt-injection phrases without
 * calling the model) and {@link PiiRedactionAdvisor} last (masks personal data for hosted models).
 */
@Component
class GuardrailCustomizer implements ChatClientCustomizer {

    private static final Logger log = LoggerFactory.getLogger(GuardrailCustomizer.class);

    /** Before chat memory, so a blocked message is not even stored. */
    static final int SAFEGUARD_ORDER = Ordered.HIGHEST_PRECEDENCE + 100;

    private final List<Advisor> advisors;

    GuardrailCustomizer(GuardrailProperties properties, @Value("${spring.ai.model.chat:ollama}") String provider) {
        List<Advisor> list = new ArrayList<>();
        if (!properties.blockedPhrases().isEmpty()) {
            list.add(SafeGuardAdvisor.builder()
                    .sensitiveWords(properties.blockedPhrases())
                    .failureResponse(properties.blockedResponse())
                    .order(SAFEGUARD_ORDER)
                    .build());
        }
        boolean redact = properties.piiMode().active(provider);
        if (redact) {
            list.add(new PiiRedactionAdvisor(new PiiRedactor()));
        }
        log.info(
                "Guardrails: {} blocked phrases, PII redaction {} (mode {}, provider {})",
                properties.blockedPhrases().size(),
                redact ? "on" : "off",
                properties.piiMode(),
                provider);
        this.advisors = List.copyOf(list);
    }

    @Override
    public void customize(ChatClient.Builder builder) {
        if (!advisors.isEmpty()) {
            builder.defaultAdvisors(advisors);
        }
    }

    List<Advisor> advisors() {
        return advisors;
    }
}
