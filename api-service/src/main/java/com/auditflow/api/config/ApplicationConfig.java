package com.auditflow.api.config;

import com.auditflow.api.application.AssistantService;
import com.auditflow.api.application.AuditService;
import com.auditflow.api.application.ChatService;
import com.auditflow.api.application.DocumentService;
import com.auditflow.api.application.EvaluationService;
import com.auditflow.api.application.HybridSearchService;
import com.auditflow.api.application.InvoiceQueryService;
import com.auditflow.api.application.QuestionAnsweringService;
import com.auditflow.api.application.port.out.AgentRuntime;
import com.auditflow.api.application.port.out.AnswerCache;
import com.auditflow.api.application.port.out.AnswerJudge;
import com.auditflow.api.application.port.out.AuditLog;
import com.auditflow.api.application.port.out.AuditTrail;
import com.auditflow.api.application.port.out.ChatHistory;
import com.auditflow.api.application.port.out.ConversationStore;
import com.auditflow.api.application.port.out.DocumentEventPublisher;
import com.auditflow.api.application.port.out.DocumentRepository;
import com.auditflow.api.application.port.out.EvalRunStore;
import com.auditflow.api.application.port.out.FileStorage;
import com.auditflow.api.application.port.out.GoldenSet;
import com.auditflow.api.application.port.out.GroundedAnswerPort;
import com.auditflow.api.application.port.out.IntentClassifier;
import com.auditflow.api.application.port.out.InvoiceReadRepository;
import com.auditflow.api.application.port.out.KeywordSearchPort;
import com.auditflow.api.application.port.out.LlmPort;
import com.auditflow.api.application.port.out.VectorSearchPort;
import com.auditflow.common.event.EventCodec;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

/** Wires the framework-free application services. */
@Configuration(proxyBeanMethods = false)
class ApplicationConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    EventCodec eventCodec(JsonMapper jsonMapper) {
        return new EventCodec(jsonMapper);
    }

    @Bean
    DocumentService documentService(
            DocumentRepository repository,
            FileStorage storage,
            DocumentEventPublisher publisher,
            UploadProperties uploadProperties,
            Clock clock) {
        return new DocumentService(repository, storage, publisher, uploadProperties.allowedContentTypes(), clock);
    }

    @Bean
    HybridSearchService hybridSearchService(
            VectorSearchPort vector, KeywordSearchPort keyword, SearchProperties properties) {
        return new HybridSearchService(vector, keyword, properties.candidateMultiplier(), properties.rrfK());
    }

    @Bean
    InvoiceQueryService invoiceQueryService(InvoiceReadRepository repository, Clock clock) {
        return new InvoiceQueryService(repository, clock);
    }

    @Bean
    ChatService chatService(
            ConversationStore conversations, ChatHistory history, IntentClassifier classifier, AgentRuntime runtime) {
        return new ChatService(conversations, history, classifier, runtime);
    }

    @Bean
    QuestionAnsweringService questionAnsweringService(
            GroundedAnswerPort rag, AnswerCache cache, AuditTrail audit, Clock clock) {
        return new QuestionAnsweringService(rag, cache, audit, clock);
    }

    @Bean
    EvaluationService evaluationService(
            GoldenSet goldenSet,
            IntentClassifier classifier,
            GroundedAnswerPort rag,
            AnswerJudge judge,
            EvalRunStore store,
            Clock clock,
            @Value("${spring.ai.model.chat:ollama}") String provider) {
        return new EvaluationService(goldenSet, classifier, rag, judge, store, clock, provider);
    }

    @Bean
    AuditService auditService(AuditLog log) {
        return new AuditService(log);
    }

    @Bean
    AssistantService assistantService(LlmPort llm) {
        return new AssistantService(llm);
    }
}
