package com.auditflow.worker.config;

import com.auditflow.common.event.EventCodec;
import com.auditflow.common.event.InvalidEventException;
import com.auditflow.common.event.Topics;
import com.auditflow.worker.adapter.in.kafka.DocFailedRecoverer;
import com.auditflow.worker.adapter.out.vector.IndexingProperties;
import com.auditflow.worker.application.ChecksumMismatchException;
import com.auditflow.worker.application.DocumentIndexingService;
import com.auditflow.worker.application.IndexSourceMissingException;
import com.auditflow.worker.application.IngestedDocumentProcessor;
import com.auditflow.worker.application.InvoiceExtractionException;
import com.auditflow.worker.application.InvoiceExtractionService;
import com.auditflow.worker.application.InvoiceTextRenderer;
import com.auditflow.worker.application.InvoiceValidator;
import com.auditflow.worker.application.UnsupportedDocumentException;
import com.auditflow.worker.application.port.out.ChunkIndex;
import com.auditflow.worker.application.port.out.DocumentCatalog;
import com.auditflow.worker.application.port.out.DocumentStatusUpdater;
import com.auditflow.worker.application.port.out.DocumentTextReader;
import com.auditflow.worker.application.port.out.ExtractionEventPublisher;
import com.auditflow.worker.application.port.out.IndexingEventPublisher;
import com.auditflow.worker.application.port.out.InvoiceExtractor;
import com.auditflow.worker.application.port.out.InvoiceStore;
import com.auditflow.worker.application.port.out.ProcessingStepStore;
import com.auditflow.worker.application.port.out.RawFileReader;
import jakarta.validation.Validator;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.ExponentialBackOffWithMaxRetries;
import tools.jackson.databind.json.JsonMapper;

/** Wiring for the worker: pipeline (validate, extract, index), retry/DLQ error handler and topics. */
@Configuration(proxyBeanMethods = false)
class WorkerConfig {

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    EventCodec eventCodec(JsonMapper jsonMapper) {
        return new EventCodec(jsonMapper);
    }

    @Bean
    InvoiceValidator invoiceValidator(Validator validator, Clock clock) {
        return new InvoiceValidator(validator, clock);
    }

    /** Extractors arrive sorted by {@code @Order}: the deterministic XML parser comes first. */
    @Bean
    InvoiceExtractionService invoiceExtractionService(List<InvoiceExtractor> extractors, InvoiceValidator validator) {
        return new InvoiceExtractionService(extractors, validator);
    }

    @Bean
    IngestedDocumentProcessor ingestedDocumentProcessor(
            ProcessingStepStore steps,
            DocumentStatusUpdater documents,
            RawFileReader files,
            InvoiceExtractionService extraction,
            InvoiceStore invoices,
            ExtractionEventPublisher events) {
        return new IngestedDocumentProcessor(steps, documents, files, extraction, invoices, events);
    }

    @Bean
    InvoiceTextRenderer invoiceTextRenderer(IndexingProperties indexing) {
        return new InvoiceTextRenderer(indexing.maxRawTextChars());
    }

    @Bean
    DocumentIndexingService documentIndexingService(
            ProcessingStepStore steps,
            DocumentCatalog catalog,
            InvoiceStore invoices,
            RawFileReader files,
            DocumentTextReader textReader,
            InvoiceTextRenderer renderer,
            ChunkIndex index,
            IndexingEventPublisher events,
            DocumentStatusUpdater documents) {
        return new DocumentIndexingService(
                steps, catalog, invoices, files, textReader, renderer, index, events, documents);
    }

    @Bean
    DocFailedRecoverer docFailedRecoverer(
            KafkaTemplate<String, String> kafka,
            EventCodec codec,
            ProcessingStepStore steps,
            DocumentStatusUpdater documents,
            @Value("${auditflow.kafka.send-timeout:5s}") Duration sendTimeout) {
        return new DocFailedRecoverer(kafka, codec, steps, documents, sendTimeout);
    }

    /** Picked up by Boot's listener container factory. */
    @Bean
    DefaultErrorHandler kafkaErrorHandler(DocFailedRecoverer recoverer, RetryProperties retry) {
        var backOff = new ExponentialBackOffWithMaxRetries(retry.maxRetries());
        backOff.setInitialInterval(retry.initialInterval().toMillis());
        backOff.setMultiplier(retry.multiplier());
        var handler = new DefaultErrorHandler(recoverer, backOff);
        // Retrying cannot fix these: send them to the DLQ immediately.
        handler.addNotRetryableExceptions(
                InvalidEventException.class,
                ChecksumMismatchException.class,
                InvoiceExtractionException.class,
                UnsupportedDocumentException.class,
                IndexSourceMissingException.class);
        return handler;
    }

    @Bean
    NewTopic docIngestedTopic() {
        return TopicBuilder.name(Topics.DOC_INGESTED).partitions(3).replicas(1).build();
    }

    @Bean
    NewTopic docExtractedTopic() {
        return TopicBuilder.name(Topics.DOC_EXTRACTED).partitions(3).replicas(1).build();
    }

    @Bean
    NewTopic docChunkedTopic() {
        return TopicBuilder.name(Topics.DOC_CHUNKED).partitions(3).replicas(1).build();
    }

    @Bean
    NewTopic docFailedTopic() {
        return TopicBuilder.name(Topics.DOC_FAILED).partitions(1).replicas(1).build();
    }
}
