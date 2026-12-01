package com.auditflow.api.config;

import com.auditflow.common.event.Topics;
import java.time.Duration;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/** Topics this service produces (doc.ingested, ai.audit.events). Created on startup if missing (dev convenience). */
@Configuration(proxyBeanMethods = false)
class KafkaTopicConfig {

    @Bean
    NewTopic docIngestedTopic() {
        return TopicBuilder.name(Topics.DOC_INGESTED).partitions(3).replicas(1).build();
    }

    @Bean
    NewTopic aiAuditTopic() {
        return TopicBuilder.name(Topics.AI_AUDIT_EVENTS)
                .partitions(3)
                .replicas(1)
                .config("retention.ms", String.valueOf(Duration.ofDays(30).toMillis()))
                .build();
    }
}
