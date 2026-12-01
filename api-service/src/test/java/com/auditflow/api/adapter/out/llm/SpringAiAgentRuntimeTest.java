package com.auditflow.api.adapter.out.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.auditflow.api.adapter.out.llm.tools.ComplianceTools;
import com.auditflow.api.adapter.out.llm.tools.InvoiceLookupTools;
import com.auditflow.api.adapter.out.llm.tools.SpendTools;
import com.auditflow.api.application.port.in.QueryInvoicesUseCase;
import com.auditflow.api.application.port.in.SearchDocumentsUseCase;
import com.auditflow.api.domain.chat.AgentType;
import com.auditflow.api.domain.chat.ChatEvent;
import com.auditflow.api.domain.search.SearchHit;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.InMemoryChatMemoryRepository;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.core.io.DefaultResourceLoader;
import reactor.core.publisher.Flux;

class SpringAiAgentRuntimeTest {

    private final ChatModel chatModel = mock(ChatModel.class);
    private final SearchDocumentsUseCase search = mock(SearchDocumentsUseCase.class);
    private final QueryInvoicesUseCase invoices = mock(QueryInvoicesUseCase.class);
    private final InMemoryChatMemoryRepository repository = new InMemoryChatMemoryRepository();
    private SpringAiAgentRuntime runtime;

    @BeforeEach
    void setUp() {
        when(chatModel.getOptions()).thenReturn(ToolCallingChatOptions.builder().build());
        var builder = ChatClient.builder(chatModel);
        runtime = new SpringAiAgentRuntime(
                builder,
                MessageWindowChatMemory.builder()
                        .chatMemoryRepository(repository)
                        .build(),
                RagAnswerAdapterTest.ragFactory(builder, search, false),
                new InvoiceLookupTools(invoices),
                new SpendTools(invoices),
                new ComplianceTools(invoices, search),
                new DefaultResourceLoader(),
                Clock.fixed(Instant.parse("2026-12-01T10:00:00Z"), ZoneOffset.UTC),
                "ollama");
    }

    @Test
    void streamsTokensThenCompletedAndRemembersTheTurn() {
        var prompt = ArgumentCaptor.forClass(Prompt.class);
        when(chatModel.stream(prompt.capture()))
                .thenReturn(Flux.just(chunk("In October "), chunk("you spent 300 EUR.")));

        List<ChatEvent> events = runtime.run(AgentType.SPEND_ANALYST, "t-1", "c-1", "Spend in October?")
                .collectList()
                .block();

        assertThat(events)
                .startsWith(new ChatEvent.Token("In October "), new ChatEvent.Token("you spent 300 EUR."))
                .last()
                .isEqualTo(new ChatEvent.Completed(
                        "c-1", AgentType.SPEND_ANALYST, "In October you spent 300 EUR.", List.of(), List.of()));
        String system = prompt.getValue().getSystemMessage().getText();
        assertThat(system).contains("spend analyst").contains("Today is 2026-12-01.");
        var options = (ToolCallingChatOptions) prompt.getValue().getOptions();
        assertThat(options.getToolCallbacks())
                .extracting(c -> c.getToolDefinition().name())
                .contains("monthly_spend_summary", "top_suppliers", "find_invoices")
                .doesNotContain("check_vat");
        assertThat(repository.findByConversationId("c-1"))
                .extracting(m -> m.getMessageType())
                .containsExactly(MessageType.USER, MessageType.ASSISTANT);
    }

    @Test
    void secondTurnSeesTheFirstOne() {
        when(chatModel.stream(any(Prompt.class))).thenReturn(Flux.just(chunk("ok")));
        runtime.run(AgentType.INVOICE_VALIDATOR, "t-1", "c-2", "Check invoice 2026/0042")
                .blockLast();
        var prompt = ArgumentCaptor.forClass(Prompt.class);
        when(chatModel.stream(prompt.capture())).thenReturn(Flux.just(chunk("ok")));

        runtime.run(AgentType.INVOICE_VALIDATOR, "t-1", "c-2", "And its VAT number?")
                .blockLast();

        assertThat(prompt.getValue().getInstructions())
                .extracting(m -> m.getText())
                .anyMatch(t -> t.contains("Check invoice 2026/0042"));
    }

    @Test
    void documentQaCitesRetrievedChunks() {
        when(search.search(anyString(), anyString(), anyInt()))
                .thenReturn(List.of(new SearchHit("c", "doc-a", 0, "Pay in 30 days", Map.of(), 0.1, 1, 1)));
        when(chatModel.stream(any(Prompt.class))).thenReturn(Flux.just(chunk("30 days [1]")));

        List<ChatEvent> events = runtime.run(AgentType.DOCUMENT_QA, "t-1", "c-3", "Payment terms?")
                .collectList()
                .block();

        var done = (ChatEvent.Completed) events.getLast();
        assertThat(done.citations()).singleElement().satisfies(c -> {
            assertThat(c.documentId()).isEqualTo("doc-a");
            assertThat(c.cited()).isTrue();
        });
    }

    @Test
    void modelErrorBecomesFailedEvent() {
        when(chatModel.stream(any(Prompt.class))).thenReturn(Flux.error(new IllegalStateException("refused")));

        List<ChatEvent> events = runtime.run(AgentType.SPEND_ANALYST, "t-1", "c-4", "x")
                .collectList()
                .block();

        assertThat(events).singleElement().isInstanceOf(ChatEvent.Failed.class);
    }

    private static ChatResponse chunk(String text) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
    }
}
