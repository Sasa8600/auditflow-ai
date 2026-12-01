package com.auditflow.api;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

/** ADR 0001: the chat model is chosen by profile only; the same code runs on both. */
class ProviderSwitchIntegrationTest {

    @Nested
    @ActiveProfiles({"test", "local"})
    class LocalProfile extends AbstractIntegrationTest {

        @Autowired
        private ApplicationContext context;

        @Test
        void usesOllama() {
            assertThat(context.getBeansOfType(ChatModel.class).values())
                    .singleElement()
                    .isInstanceOf(OllamaChatModel.class);
        }
    }

    @Nested
    @ActiveProfiles({"test", "provider"})
    @TestPropertySource(properties = "OPENAI_API_KEY=sk-test-not-real")
    class ProviderProfile extends AbstractIntegrationTest {

        @Autowired
        private ApplicationContext context;

        @Test
        void usesOpenAi() {
            assertThat(context.getBeansOfType(ChatModel.class).values())
                    .singleElement()
                    .isInstanceOf(OpenAiChatModel.class);
        }
    }
}
