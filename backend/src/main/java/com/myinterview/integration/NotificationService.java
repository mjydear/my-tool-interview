package com.myinterview.integration;

/** Minimal outbound-notification boundary for future business use cases. */
public interface NotificationService {
    void sendEmail(String recipient, String subject, String text);
}
