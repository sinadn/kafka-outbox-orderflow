package com.example.notification.controller;

import com.example.notification.entity.EmailNotification;
import com.example.notification.entity.EmailStatus;
import java.time.Instant;
import java.util.UUID;

public record NotificationResponse(UUID id, UUID orderId, String recipient, String subject,
                                   EmailStatus status, int attempts, Instant createdAt, Instant sentAt,
                                   Instant nextAttemptAt, String lastError) {
    public static NotificationResponse from(EmailNotification email) {
        return new NotificationResponse(email.getId(), email.getOrderId(), email.getRecipient(),
                email.getSubject(), email.getStatus(), email.getAttempts(), email.getCreatedAt(),
                email.getSentAt(), email.getStatus() == EmailStatus.PENDING ? email.getNextAttemptAt() : null,
                email.getLastError());
    }
}
