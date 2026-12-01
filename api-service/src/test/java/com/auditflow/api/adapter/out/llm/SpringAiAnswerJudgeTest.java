package com.auditflow.api.adapter.out.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.auditflow.api.application.port.in.SearchDocumentsUseCase;
import com.auditflow.api.domain.search.SearchHit;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;

class SpringAiAnswerJudgeTest {

    private final ChatModel chatModel = mock(ChatModel.class);
    private final SearchDocumentsUseCase search = mock(SearchDocumentsUseCase.class);

    @Test
    void runsRelevancyAndFactCheckingWithSearchContext() {
        when(chatModel.getOptions()).thenReturn(ChatOptions.builder().build());
        when(search.search("t-1", "IVA?", 5))
                .thenReturn(List.of(new SearchHit("c-1", "d", 0, "Imposta 176.00", Map.of(), 0.1, 1, 1)));
        var prompts = ArgumentCaptor.forClass(Prompt.class);
        when(chatModel.call(prompts.capture())).thenReturn(reply("YES"), reply("no"));

        var judgement = new SpringAiAnswerJudge(ChatClient.builder(chatModel), search).judge("t-1", "IVA?", "176");

        assertThat(judgement.relevant()).isTrue();
        assertThat(judgement.grounded()).isFalse();
        assertThat(prompts.getAllValues())
                .allSatisfy(p -> assertThat(p.getContents()).contains("Imposta 176.00"));
    }

    @Test
    void judgeFailureIsUndecided() {
        when(chatModel.getOptions()).thenReturn(ChatOptions.builder().build());
        when(search.search(any(), any(), org.mockito.ArgumentMatchers.anyInt())).thenReturn(List.of());
        when(chatModel.call(any(Prompt.class))).thenThrow(new IllegalStateException("down"));

        var judgement = new SpringAiAnswerJudge(ChatClient.builder(chatModel), search).judge("t-1", "q", "a");

        assertThat(judgement.relevant()).isNull();
        assertThat(judgement.grounded()).isNull();
    }

    private static ChatResponse reply(String text) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
    }
}
