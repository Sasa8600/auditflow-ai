package com.auditflow.api.adapter.out.llm;

import com.auditflow.api.adapter.out.llm.audit.AuditAdvisor;
import com.auditflow.api.application.port.out.GroundedAnswerPort;
import com.auditflow.api.application.port.out.LlmUnavailableException;
import com.auditflow.api.domain.search.GroundedAnswer;
import java.util.List;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.document.Document;
import org.springframework.ai.rag.advisor.RetrievalAugmentationAdvisor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * {@link GroundedAnswerPort} on Spring AI's modular RAG ({@link RagAdvisorFactory}). The retrieved
 * documents come back in the response metadata ({@code DOCUMENT_CONTEXT}) and become citations.
 */
@Component
class RagAnswerAdapter implements GroundedAnswerPort {

    private final ChatClient chatClient;
    private final String provider;
    private final int snippetChars;

    RagAnswerAdapter(
            ChatClient.Builder builder,
            RagAdvisorFactory rag,
            @Value("${spring.ai.model.chat:ollama}") String provider) {
        this.provider = provider;
        this.snippetChars = rag.properties().snippetChars();
        this.chatClient = builder.clone().defaultAdvisors(rag.create()).build();
    }

    @Override
    public GroundedAnswer answer(String tenantId, String question) {
        long start = System.nanoTime();
        ChatResponse response;
        try {
            response = chatClient
                    .prompt()
                    .user(question)
                    .advisors(a ->
                            a.param(HybridDocumentRetriever.TENANT_ID, tenantId).param(AuditAdvisor.OPERATION, "ask"))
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
        long latencyMs = (System.nanoTime() - start) / 1_000_000;
        return new GroundedAnswer(
                answer,
                Citations.of(answer, sources(response), snippetChars),
                provider,
                response.getMetadata().getModel(),
                latencyMs);
    }

    @SuppressWarnings("unchecked")
    private static List<Document> sources(ChatResponse response) {
        Object documents = response.getMetadata().get(RetrievalAugmentationAdvisor.DOCUMENT_CONTEXT);
        return documents instanceof List<?> list ? (List<Document>) list : List.of();
    }
}
