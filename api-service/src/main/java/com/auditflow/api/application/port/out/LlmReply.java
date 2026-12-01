package com.auditflow.api.application.port.out;

/**
 * Answer from the chat model.
 *
 * @param provider configured provider, e.g. {@code ollama} or {@code openai}
 * @param model model name reported by the provider
 */
public record LlmReply(String answer, String provider, String model, long latencyMs) {}
