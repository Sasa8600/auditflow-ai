package com.auditflow.api.adapter.out.llm.guardrail;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Guardrail settings ({@code auditflow.guardrails.*}).
 *
 * @param piiMode when prompts are redacted before they reach the chat model
 * @param blockedPhrases prompt-injection phrases that make {@code SafeGuardAdvisor} refuse a request
 * @param blockedResponse answer returned instead of calling the model when a phrase matches
 */
@Validated
@ConfigurationProperties("auditflow.guardrails")
public record GuardrailProperties(
        @NotNull PiiMode piiMode,
        List<String> blockedPhrases,
        @NotBlank String blockedResponse) {

    public GuardrailProperties {
        blockedPhrases = blockedPhrases == null ? List.of() : List.copyOf(blockedPhrases);
    }

    /** When personal data is masked. */
    public enum PiiMode {
        /** Never: only for local debugging. */
        OFF,
        /** Only when the chat model is hosted (not {@code ollama}): local models see raw text. Default. */
        PROVIDER_ONLY,
        /** Always, even for the local model. */
        ALWAYS;

        boolean active(String provider) {
            return this == ALWAYS || (this == PROVIDER_ONLY && !"ollama".equalsIgnoreCase(provider));
        }
    }
}
