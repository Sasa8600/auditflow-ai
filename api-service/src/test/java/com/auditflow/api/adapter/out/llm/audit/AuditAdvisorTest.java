package com.auditflow.api.adapter.out.llm.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.auditflow.api.application.port.out.AuditTrail;
import com.auditflow.api.domain.audit.AuditRecord;
import com.auditflow.api.domain.audit.AuditRecord.Outcome;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.SafeGuardAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import reactor.core.publisher.Flux;

class AuditAdvisorTest {

    private static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");

    private final ChatModel chatModel = mock(ChatModel.class);
    private final AuditTrail trail = mock(AuditTrail.class);
    private final ArgumentCaptor<AuditRecord> audited = ArgumentCaptor.forClass(AuditRecord.class);
    private ChatClient client;

    @BeforeEach
    void setUp() {
        when(chatModel.getOptions()).thenReturn(ChatOptions.builder().build());
        client = ChatClient.builder(chatModel)
                .defaultAdvisors(
                        new AuditAdvisor(trail, "ollama", "Blocked.", Clock.fixed(NOW, ZoneOffset.UTC)),
                        SafeGuardAdvisor.builder()
                                .sensitiveWords(List.of("jailbreak"))
                                .failureResponse("Blocked.")
                                .build())
                .build();
    }

    @Test
    void recordsTokensModelLatencyAndContext() {
        when(chatModel.call(any(Prompt.class))).thenReturn(reply("ciao"));

        client.prompt()
                .user("hello")
                .advisors(a -> a.param(AuditAdvisor.TENANT_ID, "t-1")
                        .param(AuditAdvisor.OPERATION, "chat")
                        .param(AuditAdvisor.AGENT, "SPEND_ANALYST")
                        .param(ChatMemory.CONVERSATION_ID, "c-1"))
                .call()
                .content();

        verify(trail).record(audited.capture());
        AuditRecord r = audited.getValue();
        assertThat(r.tenantId()).isEqualTo("t-1");
        assertThat(r.operation()).isEqualTo("chat");
        assertThat(r.agent()).isEqualTo("SPEND_ANALYST");
        assertThat(r.conversationId()).isEqualTo("c-1");
        assertThat(r.provider()).isEqualTo("ollama");
        assertThat(r.model()).isEqualTo("qwen3:8b");
        assertThat(r.promptTokens()).isEqualTo(12);
        assertThat(r.completionTokens()).isEqualTo(3);
        assertThat(r.outcome()).isEqualTo(Outcome.OK);
        assertThat(r.occurredAt()).isEqualTo(NOW);
        assertThat(r.promptSha256()).isEqualTo(AuditAdvisor.sha256("hello")).hasSize(64);
    }

    @Test
    void blockedRequestIsAuditedAsBlocked() {
        String answer = client.prompt().user("a jailbreak please").call().content();

        assertThat(answer).isEqualTo("Blocked.");
        verify(trail).record(audited.capture());
        assertThat(audited.getValue().outcome()).isEqualTo(Outcome.BLOCKED);
        assertThat(audited.getValue().tenantId()).isEqualTo("unknown");
        assertThat(audited.getValue().operation()).isEqualTo("chat-client");
    }

    @Test
    void modelFailureIsAuditedAndRethrown() {
        when(chatModel.call(any(Prompt.class))).thenThrow(new IllegalStateException("down"));

        assertThatThrownBy(() -> client.prompt().user("x").call().content()).isInstanceOf(IllegalStateException.class);
        verify(trail).record(audited.capture());
        assertThat(audited.getValue().outcome()).isEqualTo(Outcome.ERROR);
    }

    @Test
    void streamIsAuditedOnceWhenComplete() {
        when(chatModel.stream(any(Prompt.class))).thenReturn(Flux.just(reply("a"), reply("b")));

        List<String> tokens =
                client.prompt().user("x").stream().content().collectList().block();

        assertThat(tokens).containsExactly("a", "b");
        verify(trail).record(audited.capture());
        assertThat(audited.getValue().outcome()).isEqualTo(Outcome.OK);
    }

    @Test
    void auditFailureDoesNotFailTheCall() {
        when(chatModel.call(any(Prompt.class))).thenReturn(reply("ok"));
        doThrow(new IllegalStateException("kafka down")).when(trail).record(any());

        assertThat(client.prompt().user("x").call().content()).isEqualTo("ok");
    }

    private static ChatResponse reply(String text) {
        return new ChatResponse(
                List.of(new Generation(new AssistantMessage(text))),
                ChatResponseMetadata.builder()
                        .model("qwen3:8b")
                        .usage(new DefaultUsage(12, 3))
                        .build());
    }
}
