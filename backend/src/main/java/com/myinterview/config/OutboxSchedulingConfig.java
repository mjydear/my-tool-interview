package com.myinterview.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Scheduler infrastructure exists only when the optional Kafka relay is enabled. */
@Configuration
@EnableScheduling
@ConditionalOnProperty(prefix = "app.integrations", name = "kafka-enabled", havingValue = "true")
public class OutboxSchedulingConfig {
}
