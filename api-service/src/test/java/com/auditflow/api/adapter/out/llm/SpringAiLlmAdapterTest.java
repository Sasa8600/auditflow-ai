package com.auditflow.api.adapter.out.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.auditflow.api.application.port.out.LlmUnavailableException;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;

class SpringAiLlmAdapterTest {

    private final ChatModel chatModel = mock(ChatModel.class);
    private SpringAiLlmAdapter adapter;

    @BeforeEach
    void setUp() {
        when(chatModel.getOptions()).thenReturn(ChatOptions.builder().build());
        adapter = new SpringAiLlmAdapter(ChatClient.builder(chatModel), "ollama");
    }

    @Test
    void returnsAnswerProviderAndModel() {
        var response = new ChatResponse(
                List.of(new Generation(new AssistantMessage("Ciao!"))),
                ChatResponseMetadata.builder().model("qwen3:8b").build());
        var prompt = ArgumentCaptor.forClass(Prompt.class);
        when(chatModel.call(prompt.capture())).thenReturn(response);

        var reply = adapter.complete("system", "hello");

        assertThat(reply.answer()).isEqualTo("Ciao!");
        assertThat(reply.provider()).isEqualTo("ollama");
        assertThat(reply.model()).isEqualTo("qwen3:8b");
        assertThat(reply.latencyMs()).isNotNegative();
        assertThat(prompt.getValue().getInstructions()).hasSize(2);
    }

    @Test
    void wrapsModelFailures() {
        when(chatModel.call(any(Prompt.class))).thenThrow(new IllegalStateException("connection refused"));

        assertThatThrownBy(() -> adapter.complete("s", "u"))
                .isInstanceOf(LlmUnavailableException.class)
                .hasMessageContaining("ollama");
    }

    @Test
    void failsOnEmptyResult() {
        when(chatModel.call(any(Prompt.class))).thenReturn(new ChatResponse(List.of()));

        assertThatThrownBy(() -> adapter.complete("s", "u"))
                .isInstanceOf(LlmUnavailableException.class)
                .hasMessageContaining("no result");
    }
}
