package com.myinterview.integration;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Optional;

/** Offline-safe lock implementation: every caller proceeds without a lock. */
@Service
@ConditionalOnProperty(prefix = "app.integrations.redisson", name = "enabled", havingValue = "false", matchIfMissing = true)
public class NoopDistributedLockService implements DistributedLockService {
    private static final Lease NOOP_LEASE = () -> { };

    @Override
    public Optional<Lease> tryAcquire(String key, Duration wait, Duration lease) {
        if (key == null || key.isBlank()) throw new IllegalArgumentException("lock key is required");
        return Optional.of(NOOP_LEASE);
    }
}
