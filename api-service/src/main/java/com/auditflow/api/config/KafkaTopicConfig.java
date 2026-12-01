package com.auditflow.api.config;

import com.auditflow.common.event.Topics;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

/** Topics this service produces. Created on startup if missing (dev convenience). */
@Configuration(proxyBeanMethods = false)
class KafkaTopicConfig {

    @Bean
    NewTopic docIngestedTopic() {
        return TopicBuilder.name(Topics.DOC_INGESTED).partitions(3).replicas(1).build();
    }
}
