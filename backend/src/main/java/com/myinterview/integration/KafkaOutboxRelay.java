package com.myinterview.integration;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.myinterview.config.IntegrationProperties;
import com.myinterview.repository.OutboxEventMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Relays committed outbox rows to Kafka. A row stays PENDING unless Kafka
 * acknowledges the send, giving the system at-least-once delivery semantics.
 */
@Service
@ConditionalOnProperty(prefix = "app.integrations", name = "kafka-enabled", havingValue = "true")
public class KafkaOutboxRelay {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(KafkaOutboxRelay.class);
    private final OutboxEventMapper outbox;
    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper objectMapper;
    private final IntegrationProperties properties;
    private final boolean demoMode;
    private final boolean enabled;
    private final int batchSize;
    private final Duration sendTimeout;

    public KafkaOutboxRelay(OutboxEventMapper outbox,
                             KafkaTemplate<String, String> kafka,
                             ObjectMapper objectMapper,
                             IntegrationProperties properties,
                             @Value("${app.demo-mode:true}") boolean demoMode,
                             @Value("${app.outbox.enabled:true}") boolean enabled,
                             @Value("${app.outbox.batch-size:50}") int batchSize,
                             @Value("${app.outbox.send-timeout-seconds:10}") long sendTimeoutSeconds) {
        this.outbox = outbox;
        this.kafka = kafka;
        this.objectMapper = objectMapper;
        this.properties = properties;
        this.demoMode = demoMode;
        this.enabled = enabled;
        this.batchSize = Math.max(1, batchSize);
        this.sendTimeout = Duration.ofSeconds(Math.max(1, sendTimeoutSeconds));
    }

    @Scheduled(fixedDelayString = "${app.outbox.fixed-delay-ms:5000}")
    public void relayPendingEvents() {
        if (!enabled || demoMode) return;
        for (OutboxEventMapper.OutboxEventRow event : outbox.findPending(batchSize)) {
            if (publish(event)) {
                outbox.markPublished(event.getId(), Instant.now());
            } else {
                // Keep PENDING for a later retry. Retry count is operational metadata only.
                outbox.incrementRetryCount(event.getId());
            }
        }
    }

    private boolean publish(OutboxEventMapper.OutboxEventRow event) {
        try {
            kafka.send(properties.getKafkaTopic(), String.valueOf(event.getAggregateId()), envelope(event))
                    .get(sendTimeout.toMillis(), TimeUnit.MILLISECONDS);
            return true;
        } catch (Exception error) {
            log.warn("kafka relay failed for event {}", event.getId(), error);
            return false;
        }
    }

    private String envelope(OutboxEventMapper.OutboxEventRow event) throws JsonProcessingException {
        Map<String, Object> message = new LinkedHashMap<>();
        message.put("eventId", event.getId());
        message.put("aggregateType", event.getAggregateType());
        message.put("aggregateId", event.getAggregateId());
        message.put("type", event.getEventType());
        message.put("payload", objectMapper.readTree(event.getPayload()));
        message.put("createdAt", event.getCreatedAt());
        return objectMapper.writeValueAsString(message);
    }
}
