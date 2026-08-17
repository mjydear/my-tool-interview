package com.myinterview.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.myinterview.repository.OutboxEventMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * Writes domain events in the same transaction as their aggregate change.
 * Delivery is deliberately decoupled: Canal or a later relay can consume rows
 * whose status remains PENDING when Kafka is disabled.
 */
@Service
public class OutboxEventService {
    private final OutboxEventMapper mapper;
    private final ObjectMapper objectMapper;
    private final boolean demoMode;

    public OutboxEventService(OutboxEventMapper mapper,
                              ObjectMapper objectMapper,
                              @Value("${app.demo-mode:true}") boolean demoMode) {
        this.mapper = mapper;
        this.objectMapper = objectMapper;
        this.demoMode = demoMode;
    }

    public void append(String aggregateType, Long aggregateId, String eventType, Map<String, Object> payload) {
        if (demoMode) return;
        try {
            var row = new OutboxEventMapper.OutboxEventRow();
            row.setAggregateType(aggregateType);
            row.setAggregateId(aggregateId);
            row.setEventType(eventType);
            row.setPayload(objectMapper.writeValueAsString(payload));
            row.setStatus("PENDING");
            row.setRetryCount(0);
            mapper.insert(row);
        } catch (JsonProcessingException error) {
            // Do not commit a changed question without its durable change event.
            throw new IllegalStateException("cannot serialize outbox event", error);
        }
    }
}
