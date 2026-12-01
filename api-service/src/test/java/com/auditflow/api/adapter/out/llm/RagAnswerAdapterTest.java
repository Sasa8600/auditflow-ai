package com.auditflow.api.adapter.out.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.auditflow.api.application.port.in.SearchDocumentsUseCase;
import com.auditflow.api.application.port.out.LlmUnavailableException;
import com.auditflow.api.domain.search.Citation;
import com.auditflow.api.domain.search.GroundedAnswer;
import com.auditflow.api.domain.search.SearchHit;
import java.util.List;
import java.util.Map;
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
import org.springframework.ai.rag.Query;
import org.springframework.core.io.ClassPathResource;

class RagAnswerAdapterTest {

    private final ChatModel chatModel = mock(ChatModel.class);
    private final SearchDocumentsUseCase search = mock(SearchDocumentsUseCase.class);
    private RagAnswerAdapter adapter;

    @BeforeEach
    void setUp() {
        when(chatModel.getOptions()).thenReturn(ChatOptions.builder().build());
        adapter = adapter(false);
    }

    private RagAnswerAdapter adapter(boolean rewrite) {
        var builder = ChatClient.builder(chatModel);
        return new RagAnswerAdapter(builder, ragFactory(builder, search, rewrite), "ollama");
    }

    static RagAdvisorFactory ragFactory(ChatClient.Builder builder, SearchDocumentsUseCase search, boolean rewrite) {
        return new RagAdvisorFactory(
                builder,
                search,
                new RagProperties(2, rewrite, 20),
                new ClassPathResource("prompts/rag-answer.st"),
                new ClassPathResource("prompts/rag-no-context.st"));
    }

    @Test
    void answersFromNumberedSourcesAndMarksCitedOnes() {
        when(search.search("t-1", "What is the VAT of 2026/0042?", 2))
                .thenReturn(List.of(
                        hit("c-1", "doc-a", "Invoice 2026/0042 total VAT 176.00 EUR, supplier Rossi Forniture"),
                        hit("c-2", "doc-b", "Invoice 2026/0107 total VAT 22.00 EUR")));
        var prompt = ArgumentCaptor.forClass(Prompt.class);
        when(chatModel.call(prompt.capture())).thenReturn(reply("The VAT is 176.00 EUR [1]."));

        GroundedAnswer answer = adapter.answer("t-1", "What is the VAT of 2026/0042?");

        String sent = prompt.getValue().getUserMessage().getText();
        assertThat(sent)
                .contains("[1] file doc-a.xml, document doc-a, chunk 0")
                .contains("Invoice 2026/0042 total VAT 176.00")
                .contains("[2] file doc-b.xml")
                .contains("Question: What is the VAT of 2026/0042?");
        assertThat(answer.answer()).isEqualTo("The VAT is 176.00 EUR [1].");
        assertThat(answer.provider()).isEqualTo("ollama");
        assertThat(answer.model()).isEqualTo("qwen3:8b");
        assertThat(answer.citations()).extracting(Citation::cited).containsExactly(true, false);
        Citation first = answer.citations().get(0);
        assertThat(first.index()).isEqualTo(1);
        assertThat(first.documentId()).isEqualTo("doc-a");
        assertThat(first.fileName()).isEqualTo("doc-a.xml");
        assertThat(first.snippet()).hasSize(21).endsWith("…");
    }

    @Test
    void withoutSourcesTheModelIsToldToRefuse() {
        when(search.search(anyString(), anyString(), anyInt())).thenReturn(List.of());
        var prompt = ArgumentCaptor.forClass(Prompt.class);
        when(chatModel.call(prompt.capture()))
                .thenReturn(reply("I could not find this in your documents. / Non ho trovato..."));

        GroundedAnswer answer = adapter.answer("t-1", "Who won the World Cup?");

        assertThat(prompt.getValue().getUserMessage().getText())
                .contains("No document in the user's archive matches")
                .doesNotContain("World Cup");
        assertThat(answer.citations()).isEmpty();
    }

    @Test
    void rewriteQueryTransformerRewritesBeforeRetrieval() {
        when(chatModel.call(any(Prompt.class)))
                .thenReturn(reply("invoice 2026/0042 VAT"))
                .thenReturn(reply("176.00 EUR [1]"));
        when(search.search(eq("t-1"), eq("invoice 2026/0042 VAT"), eq(2)))
                .thenReturn(List.of(hit("c-1", "doc-a", "VAT 176.00")));

        GroundedAnswer answer = adapter(true).answer("t-1", "hey, can you tell me the vat on 2026/0042 please");

        assertThat(answer.citations())
                .singleElement()
                .extracting(Citation::cited)
                .isEqualTo(true);
    }

    @Test
    void wrapsModelAndSearchFailures() {
        when(search.search(anyString(), anyString(), anyInt())).thenThrow(new IllegalStateException("db down"));

        assertThatThrownBy(() -> adapter.answer("t-1", "q"))
                .isInstanceOf(LlmUnavailableException.class)
                .hasMessageContaining("ollama");
        verify(chatModel, never()).call(any(Prompt.class));
    }

    @Test
    void failsOnEmptyResult() {
        when(search.search(anyString(), anyString(), anyInt())).thenReturn(List.of());
        when(chatModel.call(any(Prompt.class))).thenReturn(new ChatResponse(List.of()));

        assertThatThrownBy(() -> adapter.answer("t-1", "q")).isInstanceOf(LlmUnavailableException.class);
    }

    @Test
    void retrieverFailsClosedWithoutTenant() {
        var retriever = new HybridDocumentRetriever(search, 3);

        assertThatThrownBy(() -> retriever.retrieve(new Query("q"))).isInstanceOf(IllegalStateException.class);
        verify(search, never()).search(anyString(), anyString(), anyInt());
    }

    private static SearchHit hit(String chunkId, String documentId, String text) {
        return new SearchHit(chunkId, documentId, 0, text, Map.of("fileName", documentId + ".xml"), 0.03, 1, 1);
    }

    private static ChatResponse reply(String text) {
        return new ChatResponse(
                List.of(new Generation(new AssistantMessage(text))),
                ChatResponseMetadata.builder().model("qwen3:8b").build());
    }
}
