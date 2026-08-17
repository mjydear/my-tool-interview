package com.myinterview.integration;

import java.time.Duration;
import java.util.Optional;

/**
 * Minimal distributed-lock boundary for future critical sections. Callers get
 * an AutoCloseable lease and must use try-with-resources so every acquired
 * lock is released on both success and failure.
 */
public interface DistributedLockService {
    Optional<Lease> tryAcquire(String key, Duration wait, Duration lease);

    interface Lease extends AutoCloseable {
        @Override
        void close();
    }
}
