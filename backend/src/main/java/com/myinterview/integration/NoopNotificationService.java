package com.myinterview.integration;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/** Offline-safe notification implementation; it intentionally performs no I/O. */
@Service
@ConditionalOnProperty(prefix = "app.integrations.smtp", name = "enabled", havingValue = "false", matchIfMissing = true)
public class NoopNotificationService implements NotificationService {
    @Override
    public void sendEmail(String recipient, String subject, String text) {
        // Notifications are optional and have no business wiring yet.
    }
}
