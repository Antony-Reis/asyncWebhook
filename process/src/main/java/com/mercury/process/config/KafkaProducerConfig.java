package com.mercury.process.config;

import com.mercury.process.utils.DLQEventDto;
import org.springframework.boot.kafka.autoconfigure.KafkaProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;

@Configuration
public class KafkaProducerConfig {

    @Bean
    public ProducerFactory<String, DLQEventDto> dlqProducerFactory(KafkaProperties kafkaProperties) {
        return new DefaultKafkaProducerFactory<>(kafkaProperties.buildProducerProperties());
    }

    @Bean
    public KafkaTemplate<String, DLQEventDto> dlqKafkaTemplate(ProducerFactory<String, DLQEventDto> dlqProducerFactory) {
        return new KafkaTemplate<>(dlqProducerFactory);
    }
}
