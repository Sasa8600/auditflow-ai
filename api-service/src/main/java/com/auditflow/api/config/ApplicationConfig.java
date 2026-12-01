package com.auditflow.api.config;

import com.auditflow.api.application.AssistantService;
import com.auditflow.api.application.DocumentService;
import com.auditflow.api.application.HybridSearchService;
import com.auditflow.api.application.InvoiceQueryService;
import com.auditflow.api.application.QuestionAnsweringService;
import com.auditflow.api.application.port.out.DocumentEventPublisher;
import com.auditflow.api.application.port.out.DocumentRepository;
import com.auditflow.api.application.port.out.FileStorage;
import com.auditflow.api.application.port.out.GroundedAnswerPort;
import com.auditflow.api.application.port.out.InvoiceReadRepository;
import com.auditflow.api.application.port.out.KeywordSearchPort;
import com.auditflow.api.application.port.out.LlmPort;
import com.auditflow.api.application.port.out.VectorSearchPort;
import com.auditflow.common.event.EventCodec;
import java.time.Clock;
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
    QuestionAnsweringService questionAnsweringService(GroundedAnswerPort rag) {
        return new QuestionAnsweringService(rag);
    }

    @Bean
    AssistantService assistantService(LlmPort llm) {
        return new AssistantService(llm);
    }
}
