package com.auditflow.api.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.auditflow.api.application.port.out.LlmReply;
import org.junit.jupiter.api.Test;

class AssistantServiceTest {

    @Test
    void passesSystemPromptAndStrippedMessage() {
        var service = new AssistantService(
                (system, user) -> new LlmReply(system.startsWith("You are AuditFlow") + ":" + user, "ollama", "m", 1));

        assertThat(service.ask("  ciao  ").answer()).isEqualTo("true:ciao");
    }

    @Test
    void rejectsBlankMessage() {
        var service = new AssistantService((system, user) -> null);

        assertThatThrownBy(() -> service.ask(" ")).isInstanceOf(IllegalArgumentException.class);
    }
}
