package com.auditflow.worker.config;

import com.auditflow.common.event.EventCodec;
import com.auditflow.common.event.InvalidEventException;
import com.auditflow.common.event.Topics;
import com.auditflow.worker.adapter.in.kafka.DocFailedRecoverer;
import com.auditflow.worker.application.ChecksumMismatchException;
import com.auditflow.worker.application.IngestedDocumentProcessor;
import com.auditflow.worker.application.port.out.DocumentStatusUpdater;
import com.auditflow.worker.application.port.out.ProcessingStepStore;
import com.auditflow.worker.application.port.out.RawFileReader;
import java.time.Clock;
import java.time.Duration;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.ExponentialBackOffWithMaxRetries;
import tools.jackson.databind.json.JsonMapper;

/** Wiring for the worker: use case, retry/DLQ error handler and topics. */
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
    IngestedDocumentProcessor ingestedDocumentProcessor(
            ProcessingStepStore steps, DocumentStatusUpdater documents, RawFileReader files) {
        return new IngestedDocumentProcessor(steps, documents, files);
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
        handler.addNotRetryableExceptions(InvalidEventException.class, ChecksumMismatchException.class);
        return handler;
    }

    @Bean
    NewTopic docIngestedTopic() {
        return TopicBuilder.name(Topics.DOC_INGESTED).partitions(3).replicas(1).build();
    }

    @Bean
    NewTopic docFailedTopic() {
        return TopicBuilder.name(Topics.DOC_FAILED).partitions(1).replicas(1).build();
    }
}
