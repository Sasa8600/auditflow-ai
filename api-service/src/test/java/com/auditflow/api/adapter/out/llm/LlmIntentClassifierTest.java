package com.auditflow.api.adapter.out.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.auditflow.api.domain.chat.AgentType;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.core.io.ClassPathResource;

class LlmIntentClassifierTest {

    @Test
    void parsesStructuredRouteDecision() {
        ChatModel chatModel = mock(ChatModel.class);
        when(chatModel.getOptions()).thenReturn(ChatOptions.builder().build());
        var prompt = ArgumentCaptor.forClass(Prompt.class);
        when(chatModel.call(prompt.capture()))
                .thenReturn(new ChatResponse(List.of(new Generation(
                        new AssistantMessage("{\"agent\":\"SPEND_ANALYST\",\"reason\":\"totals per month\"}")))));
        var classifier =
                new LlmIntentClassifier(ChatClient.builder(chatModel), new ClassPathResource("prompts/router.st"));

        assertThat(classifier.classify("Quanto abbiamo speso a ottobre?")).isEqualTo(AgentType.SPEND_ANALYST);
        assertThat(prompt.getValue().getSystemMessage().getText()).contains("SPEND_ANALYST");
        assertThat(prompt.getValue().getUserMessage().getText()).contains("Quanto abbiamo speso");
        assertThat(prompt.getValue().getOptions().getTemperature()).isZero();
    }
}
