package com.myinterview.integration;

import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/** Redisson-backed implementation. It is absent unless explicitly enabled. */
@Service
@ConditionalOnProperty(prefix = "app.integrations.redisson", name = "enabled", havingValue = "true")
public class RedissonDistributedLockService implements DistributedLockService {
    private final RedissonClient client;

    public RedissonDistributedLockService(RedissonClient client) {
        this.client = client;
    }

    @Override
    public Optional<Lease> tryAcquire(String key, Duration wait, Duration lease) {
        if (key == null || key.isBlank()) throw new IllegalArgumentException("lock key is required");
        Duration safeWait = positive(wait, Duration.ZERO);
        Duration safeLease = positive(lease, Duration.ofSeconds(30));
        RLock lock = client.getLock(key);
        try {
            if (!lock.tryLock(safeWait.toMillis(), safeLease.toMillis(), TimeUnit.MILLISECONDS)) return Optional.empty();
            return Optional.of(() -> {
                if (lock.isHeldByCurrentThread()) lock.unlock();
            });
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
    }

    private Duration positive(Duration value, Duration fallback) {
        return value == null || value.isNegative() || value.isZero() ? fallback : value;
    }
}
