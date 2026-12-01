package com.auditflow.api.adapter.out.llm;

import com.auditflow.api.application.port.in.SearchDocumentsUseCase;
import java.util.List;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.ai.rag.advisor.RetrievalAugmentationAdvisor;
import org.springframework.ai.rag.generation.augmentation.ContextualQueryAugmenter;
import org.springframework.ai.rag.preretrieval.query.transformation.QueryTransformer;
import org.springframework.ai.rag.preretrieval.query.transformation.RewriteQueryTransformer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

/**
 * Builds the Spring AI modular RAG advisor used by {@code /ask} and the document Q&A agent:
 * optional {@link RewriteQueryTransformer} → {@link HybridDocumentRetriever} → {@link
 * ContextualQueryAugmenter} with numbered sources and a fixed refusal when nothing is found.
 */
@Component
class RagAdvisorFactory {

    private final ChatClient.Builder builder;
    private final SearchDocumentsUseCase search;
    private final RagProperties properties;
    private final Resource answerPrompt;
    private final Resource noContextPrompt;

    RagAdvisorFactory(
            ChatClient.Builder builder,
            SearchDocumentsUseCase search,
            RagProperties properties,
            @Value("classpath:prompts/rag-answer.st") Resource answerPrompt,
            @Value("classpath:prompts/rag-no-context.st") Resource noContextPrompt) {
        this.builder = builder;
        this.search = search;
        this.properties = properties;
        this.answerPrompt = answerPrompt;
        this.noContextPrompt = noContextPrompt;
    }

    RetrievalAugmentationAdvisor create() {
        List<QueryTransformer> transformers = properties.rewriteQuery()
                ? List.of(RewriteQueryTransformer.builder()
                        .chatClientBuilder(builder.clone())
                        .build())
                : List.of();
        return RetrievalAugmentationAdvisor.builder()
                .queryTransformers(transformers)
                .documentRetriever(new HybridDocumentRetriever(search, properties.topK()))
                .queryAugmenter(ContextualQueryAugmenter.builder()
                        .promptTemplate(new PromptTemplate(answerPrompt))
                        .emptyContextPromptTemplate(new PromptTemplate(noContextPrompt))
                        .allowEmptyContext(false)
                        .documentFormatter(Citations::formatSources)
                        .build())
                .build();
    }

    RagProperties properties() {
        return properties;
    }
}
