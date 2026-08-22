package com.myinterview.integration;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.myinterview.config.IntegrationProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

import java.util.Map;

/** Publishes domain events when Kafka is enabled; otherwise safely runs as a no-op demo publisher. */
public interface EventPublisher {
    void publish(String type, Map<String, Object> payload);

    @Service
    @ConditionalOnProperty(prefix = "app.integrations", name = "kafka-enabled", havingValue = "true")
    class KafkaEventPublisher implements EventPublisher {
        private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(KafkaEventPublisher.class);
        private final KafkaTemplate<String, String> kafka;
        private final ObjectMapper mapper;
        private final IntegrationProperties properties;
        public KafkaEventPublisher(KafkaTemplate<String, String> kafka, ObjectMapper mapper, IntegrationProperties properties) {
            this.kafka = kafka; this.mapper = mapper; this.properties = properties;
        }
        @Override public void publish(String type, Map<String, Object> payload) {
            try {
                kafka.send(properties.getKafkaTopic(), mapper.writeValueAsString(Map.of("type", type, "payload", payload)));
            } catch (JsonProcessingException error) {
                /* keep API available in demo mode */
                log.warn("kafka publish failed for event type {}", type, error);
            }
        }
    }

    @Service
    @ConditionalOnProperty(prefix = "app.integrations", name = "kafka-enabled", havingValue = "false", matchIfMissing = true)
    class NoopEventPublisher implements EventPublisher {
        @Override public void publish(String type, Map<String, Object> payload) { }
    }
}
