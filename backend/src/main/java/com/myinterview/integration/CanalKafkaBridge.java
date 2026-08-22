package com.myinterview.integration;

import com.alibaba.otter.canal.client.CanalConnector;
import com.alibaba.otter.canal.client.CanalConnectors;
import com.alibaba.otter.canal.protocol.Message;
import com.alibaba.otter.canal.protocol.exception.CanalClientException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.SmartLifecycle;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Optional TCP Canal consumer that relays raw binlog messages to Kafka. It
 * starts only when both Canal and Kafka are deliberately enabled. A message is
 * acknowledged only after Kafka accepts it, allowing Canal to redeliver it on
 * a restart or temporary Kafka outage.
 */
@Service
@ConditionalOnExpression("${app.integrations.canal.enabled:false} && ${app.integrations.kafka-enabled:false}")
public class CanalKafkaBridge implements SmartLifecycle {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(CanalKafkaBridge.class);
    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper mapper;
    private final String host;
    private final int port;
    private final String destination;
    private final String username;
    private final String password;
    private final String filter;
    private final String topic;
    private final int batchSize;
    private final Duration sendTimeout;
    private final AtomicBoolean running = new AtomicBoolean();
    private final ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "canal-kafka-bridge");
        thread.setDaemon(true);
        return thread;
    });
    private volatile CanalConnector connector;
    private volatile Future<?> task;

    public CanalKafkaBridge(KafkaTemplate<String, String> kafka,
                            ObjectMapper mapper,
                            @Value("${app.integrations.canal.host:localhost}") String host,
                            @Value("${app.integrations.canal.port:11111}") int port,
                            @Value("${app.integrations.canal.destination:example}") String destination,
                            @Value("${app.integrations.canal.username:}") String username,
                            @Value("${app.integrations.canal.password:}") String password,
                            @Value("${app.integrations.canal.filter:.*\\..*}") String filter,
                            @Value("${app.integrations.canal.kafka-topic:canal.changes}") String topic,
                            @Value("${app.integrations.canal.batch-size:100}") int batchSize,
                            @Value("${app.integrations.canal.send-timeout-seconds:10}") long sendTimeoutSeconds) {
        this.kafka = kafka;
        this.mapper = mapper;
        this.host = host;
        this.port = Math.max(1, port);
        this.destination = destination;
        this.username = username;
        this.password = password;
        this.filter = filter;
        this.topic = topic;
        this.batchSize = Math.max(1, batchSize);
        this.sendTimeout = Duration.ofSeconds(Math.max(1, sendTimeoutSeconds));
    }

    @Override
    public synchronized void start() {
        if (!running.compareAndSet(false, true)) return;
        connector = CanalConnectors.newSingleConnector(new InetSocketAddress(host, port), destination, username, password);
        task = worker.submit(this::consume);
    }

    @Override
    public synchronized void stop() {
        if (!running.compareAndSet(true, false)) return;
        closeConnector();
        Future<?> current = task;
        if (current != null) current.cancel(true);
    }

    @Override
    public boolean isRunning() {
        return running.get();
    }

    @Override
    public boolean isAutoStartup() {
        return true;
    }

    @Override
    public int getPhase() {
        return Integer.MAX_VALUE - 100;
    }

    @Override
    public void stop(Runnable callback) {
        stop();
        callback.run();
    }

    private void consume() {
        while (running.get() && !Thread.currentThread().isInterrupted()) {
            try {
                CanalConnector current = connector;
                if (current == null) return;
                current.connect();
                current.subscribe(filter);
                current.rollback();
                while (running.get() && !Thread.currentThread().isInterrupted()) relayNext(current);
            } catch (CanalClientException error) {
                log.warn("canal connection failed, retrying", error);
                disconnectQuietly();
                awaitReconnect();
            } catch (RuntimeException error) {
                log.warn("canal consume error, retrying", error);
                disconnectQuietly();
                awaitReconnect();
            }
        }
    }

    private void relayNext(CanalConnector current) {
        Message message = current.getWithoutAck(batchSize);
        long batchId = message.getId();
        if (batchId == -1 || message.getEntries().isEmpty()) {
            awaitEmptyPoll();
            return;
        }
        try {
            String payload = mapper.writeValueAsString(envelope(message));
            kafka.send(topic, String.valueOf(batchId), payload)
                    .get(sendTimeout.toMillis(), TimeUnit.MILLISECONDS);
            current.ack(batchId);
        } catch (JsonProcessingException error) {
            current.rollback(batchId);
        } catch (Exception error) {
            current.rollback(batchId);
            throw new IllegalStateException("unable to relay Canal batch " + batchId, error);
        }
    }

    private Map<String, Object> envelope(Message message) {
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("source", "canal");
        value.put("destination", destination);
        value.put("batchId", message.getId());
        // Canal entries are Protobuf messages. Send their wire representation
        // rather than relying on Jackson's support for generated message types.
        value.put("entries", message.getEntries().stream()
                .map(entry -> Base64.getEncoder().encodeToString(entry.toByteArray()))
                .toList());
        return value;
    }

    private void awaitReconnect() {
        try {
            Thread.sleep(1_000);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
        }
    }

    private void awaitEmptyPoll() {
        try {
            Thread.sleep(200);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
        }
    }

    private void disconnectQuietly() {
        CanalConnector current = connector;
        if (current == null) return;
        try {
            current.disconnect();
        } catch (RuntimeException ignored) {
            // Connection failures are retried by the worker while it is enabled.
        }
    }

    private void closeConnector() {
        disconnectQuietly();
        try {
            worker.shutdownNow();
        } catch (RuntimeException ignored) {
            // Application shutdown must continue even when a client misbehaves.
        }
    }
}
