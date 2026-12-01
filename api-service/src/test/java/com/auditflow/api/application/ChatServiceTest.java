package com.auditflow.api.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.auditflow.api.application.port.out.AgentRuntime;
import com.auditflow.api.application.port.out.ChatHistory;
import com.auditflow.api.application.port.out.ConversationStore;
import com.auditflow.api.application.port.out.IntentClassifier;
import com.auditflow.api.domain.chat.AgentType;
import com.auditflow.api.domain.chat.ChatEvent;
import com.auditflow.api.domain.chat.ChatMessage;
import java.util.List;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Flux;

class ChatServiceTest {

    private final ConversationStore conversations = mock(ConversationStore.class);
    private final ChatHistory history = mock(ChatHistory.class);
    private final IntentClassifier classifier = mock(IntentClassifier.class);
    private final AgentRuntime runtime = mock(AgentRuntime.class);
    private final ChatService service = new ChatService(conversations, history, classifier, runtime);

    @Test
    void newConversationIsCreatedRoutedAndStarted() {
        when(conversations.create("t-1", "How much did we spend?")).thenReturn("c-1");
        when(classifier.classify("How much did we spend?")).thenReturn(AgentType.SPEND_ANALYST);
        when(runtime.run(AgentType.SPEND_ANALYST, "t-1", "c-1", "How much did we spend?"))
                .thenReturn(Flux.just(new ChatEvent.Token("42")));

        List<ChatEvent> events = service.chat("t-1", null, " How much did we spend? ")
                .collectList()
                .block();

        assertThat(events)
                .containsExactly(new ChatEvent.Started("c-1", AgentType.SPEND_ANALYST), new ChatEvent.Token("42"));
    }

    @Test
    void existingConversationMustBelongToTenant() {
        when(conversations.exists("t-1", "c-9")).thenReturn(false);

        assertThatThrownBy(() -> service.chat("t-1", "c-9", "hi")).isInstanceOf(ConversationNotFoundException.class);
        verify(runtime, never()).run(org.mockito.ArgumentMatchers.any(), anyString(), anyString(), anyString());
    }

    @Test
    void existingConversationIsTouched() {
        when(conversations.exists("t-1", "c-1")).thenReturn(true);
        when(classifier.classify("ciao")).thenReturn(AgentType.DOCUMENT_QA);
        when(runtime.run(AgentType.DOCUMENT_QA, "t-1", "c-1", "ciao")).thenReturn(Flux.empty());

        service.chat("t-1", "c-1", "ciao").blockLast();

        verify(conversations).touch("c-1");
    }

    @Test
    void classifierFailureOrNullFallsBackToKeywords() {
        when(classifier.classify("Quanto abbiamo speso a ottobre?")).thenThrow(new IllegalStateException("down"));
        when(classifier.classify("Is P.IVA 01234567897 valid?")).thenReturn(null);

        assertThat(service.route("Quanto abbiamo speso a ottobre?")).isEqualTo(AgentType.SPEND_ANALYST);
        assertThat(service.route("Is P.IVA 01234567897 valid?")).isEqualTo(AgentType.INVOICE_VALIDATOR);
    }

    @Test
    void historyAndDeleteCheckOwnership() {
        when(conversations.exists("t-1", "c-1")).thenReturn(true);
        when(history.messages("c-1")).thenReturn(List.of(new ChatMessage("USER", "hi")));

        assertThat(service.history("t-1", "c-1")).hasSize(1);
        service.delete("t-1", "c-1");
        verify(history).delete("c-1");
        verify(conversations).delete("c-1");
        assertThatThrownBy(() -> service.history("t-2", "c-1")).isInstanceOf(ConversationNotFoundException.class);
    }

    @Test
    void validatesMessage() {
        assertThatThrownBy(() -> service.chat("t-1", null, " ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.chat("t-1", null, "x".repeat(4001)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
