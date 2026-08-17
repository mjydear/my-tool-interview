package com.myinterview.integration;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/** SMTP implementation, intentionally inactive until explicitly configured. */
@Service
@ConditionalOnProperty(prefix = "app.integrations.smtp", name = "enabled", havingValue = "true")
public class SmtpNotificationService implements NotificationService {
    private final ObjectProvider<JavaMailSender> sender;
    private final String from;

    public SmtpNotificationService(ObjectProvider<JavaMailSender> sender,
                                   @Value("${app.integrations.smtp.from:}") String from) {
        this.sender = sender;
        this.from = from;
    }

    @Override
    public void sendEmail(String recipient, String subject, String text) {
        if (recipient == null || recipient.isBlank()) throw new IllegalArgumentException("email recipient is required");
        if (from == null || from.isBlank()) throw new IllegalStateException("SMTP sender is not configured");
        JavaMailSender configuredSender = sender.getIfAvailable();
        if (configuredSender == null) throw new IllegalStateException("SMTP client is not configured; set spring.mail.host and credentials");
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(recipient);
        message.setSubject(subject == null ? "" : subject);
        message.setText(text == null ? "" : text);
        configuredSender.send(message);
    }
}
