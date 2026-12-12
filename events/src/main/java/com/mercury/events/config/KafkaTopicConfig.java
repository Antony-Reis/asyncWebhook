package com.mercury.events.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class KafkaTopicConfig {

    public static final String EVENT_PENDING = "outbox.event";

    @Bean
    public NewTopic eventPendingTopic() {
        return TopicBuilder.name(EVENT_PENDING)
                .partitions(3)
                .replicas(1)
                .config("retention.ms", "604800000") // 7 dias
                .build();
    }
}
