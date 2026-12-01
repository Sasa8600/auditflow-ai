package com.auditflow.api.adapter.out.llm;

import com.auditflow.api.application.port.in.SearchDocumentsUseCase;
import com.auditflow.api.application.port.out.GroundedAnswerPort;
import com.auditflow.api.application.port.out.LlmUnavailableException;
import com.auditflow.api.domain.search.Citation;
import com.auditflow.api.domain.search.GroundedAnswer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.ai.document.Document;
import org.springframework.ai.rag.advisor.RetrievalAugmentationAdvisor;
import org.springframework.ai.rag.generation.augmentation.ContextualQueryAugmenter;
import org.springframework.ai.rag.preretrieval.query.transformation.QueryTransformer;
import org.springframework.ai.rag.preretrieval.query.transformation.RewriteQueryTransformer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

/**
 * {@link GroundedAnswerPort} on Spring AI's modular RAG: {@link RetrievalAugmentationAdvisor} with
 * our {@link HybridDocumentRetriever}, an optional {@link RewriteQueryTransformer} and a {@link
 * ContextualQueryAugmenter} that numbers the sources and refuses to answer without context. The
 * retrieved documents come back in the response metadata and become the citations.
 */
@Component
class RagAnswerAdapter implements GroundedAnswerPort {

    private static final Pattern MARKER = Pattern.compile("\\[(\\d{1,2})]");

    private final ChatClient chatClient;
    private final String provider;
    private final int snippetChars;

    RagAnswerAdapter(
            ChatClient.Builder builder,
            SearchDocumentsUseCase search,
            RagProperties properties,
            @Value("${spring.ai.model.chat:ollama}") String provider,
            @Value("classpath:prompts/rag-answer.st") Resource answerPrompt,
            @Value("classpath:prompts/rag-no-context.st") Resource noContextPrompt) {
        this.provider = provider;
        this.snippetChars = properties.snippetChars();
        List<QueryTransformer> transformers = properties.rewriteQuery()
                ? List.of(RewriteQueryTransformer.builder()
                        .chatClientBuilder(builder.clone())
                        .build())
                : List.of();
        var rag = RetrievalAugmentationAdvisor.builder()
                .queryTransformers(transformers)
                .documentRetriever(new HybridDocumentRetriever(search, properties.topK()))
                .queryAugmenter(ContextualQueryAugmenter.builder()
                        .promptTemplate(new PromptTemplate(answerPrompt))
                        .emptyContextPromptTemplate(new PromptTemplate(noContextPrompt))
                        .allowEmptyContext(false)
                        .documentFormatter(RagAnswerAdapter::formatSources)
                        .build())
                .build();
        this.chatClient = builder.clone().defaultAdvisors(rag).build();
    }

    @Override
    public GroundedAnswer answer(String tenantId, String question) {
        long start = System.nanoTime();
        ChatResponse response;
        try {
            response = chatClient
                    .prompt()
                    .user(question)
                    .advisors(a -> a.param(HybridDocumentRetriever.TENANT_ID, tenantId))
                    .call()
                    .chatResponse();
        } catch (RuntimeException e) {
            // Retrieval runs inside the advisor chain, so search failures land here too.
            throw new LlmUnavailableException("RAG with chat model '" + provider + "' failed: " + e.getMessage(), e);
        }
        if (response == null || response.getResult() == null) {
            throw new LlmUnavailableException("Chat model '" + provider + "' returned no result", null);
        }
        String answer = response.getResult().getOutput().getText();
        List<Document> sources = sources(response);
        long latencyMs = (System.nanoTime() - start) / 1_000_000;
        return new GroundedAnswer(
                answer,
                citations(answer, sources),
                provider,
                response.getMetadata().getModel(),
                latencyMs);
    }

    /** Sources as the model sees them: {@code [n]} header with file, document and chunk, then text. */
    static String formatSources(List<Document> documents) {
        var text = new StringBuilder();
        for (int i = 0; i < documents.size(); i++) {
            Document d = documents.get(i);
            var meta = d.getMetadata();
            text.append('[')
                    .append(i + 1)
                    .append("] file ")
                    .append(meta.getOrDefault(HybridDocumentRetriever.FILE_NAME, "unknown"))
                    .append(", document ")
                    .append(meta.get(HybridDocumentRetriever.DOCUMENT_ID))
                    .append(", chunk ")
                    .append(meta.get(HybridDocumentRetriever.CHUNK_INDEX))
                    .append('\n')
                    .append(d.getText())
                    .append("\n\n");
        }
        return text.toString().strip();
    }

    @SuppressWarnings("unchecked")
    private static List<Document> sources(ChatResponse response) {
        Object documents = response.getMetadata().get(RetrievalAugmentationAdvisor.DOCUMENT_CONTEXT);
        return documents instanceof List<?> list ? (List<Document>) list : List.of();
    }

    List<Citation> citations(String answer, List<Document> sources) {
        Set<Integer> cited = new HashSet<>();
        Matcher m = MARKER.matcher(answer == null ? "" : answer);
        while (m.find()) {
            cited.add(Integer.parseInt(m.group(1)));
        }
        List<Citation> citations = new ArrayList<>(sources.size());
        for (int i = 0; i < sources.size(); i++) {
            Document d = sources.get(i);
            var meta = d.getMetadata();
            String text = d.getText() == null ? "" : d.getText();
            Object chunk = meta.get(HybridDocumentRetriever.CHUNK_INDEX);
            Object file = meta.get(HybridDocumentRetriever.FILE_NAME);
            citations.add(new Citation(
                    i + 1,
                    String.valueOf(meta.get(HybridDocumentRetriever.DOCUMENT_ID)),
                    chunk instanceof Number n ? n.intValue() : 0,
                    file == null ? null : file.toString(),
                    text.length() > snippetChars ? text.substring(0, snippetChars) + "…" : text,
                    d.getScore() == null ? 0.0 : d.getScore(),
                    cited.contains(i + 1)));
        }
        return citations;
    }
}
