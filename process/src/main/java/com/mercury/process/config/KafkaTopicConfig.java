package com.mercury.process.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class KafkaTopicConfig {
    public static final String EVENT_DLQ = "event-dlq";
    public static final String EVENT_DLQ_RETRY = "eventDLQ-retry";

    @Bean
    public NewTopic eventDlqTopic() {
        return TopicBuilder.name(EVENT_DLQ)
                .partitions(2)
                .replicas(1)
                .build();
    }

    @Bean
    public NewTopic eventDlqRetryTopic() {
        return TopicBuilder.name(EVENT_DLQ_RETRY)
                .partitions(2)
                .replicas(1)
                .build();
    }
}
