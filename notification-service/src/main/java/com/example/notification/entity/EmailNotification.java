package com.example.notification.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "email_notifications")
public class EmailNotification {
    @Id private UUID id;
    @Column(nullable = false, unique = true) private UUID eventId;
    @Column(nullable = false, unique = true) private UUID orderId;
    @Column(nullable = false, length = 254) private String recipient;
    @Column(nullable = false) private String subject;
    @Column(nullable = false, columnDefinition = "text") private String body;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20) private EmailStatus status;
    @Column(nullable = false) private int attempts;
    @Column(nullable = false) private Instant createdAt;
    @Column(nullable = false) private Instant nextAttemptAt;
    private Instant sentAt;
    private String lastError;

    protected EmailNotification() { }

    public EmailNotification(UUID id, UUID eventId, UUID orderId, String recipient,
                             String subject, String body, Instant now) {
        this.id = id;
        this.eventId = eventId;
        this.orderId = orderId;
        this.recipient = recipient;
        this.subject = subject;
        this.body = body;
        this.status = EmailStatus.PENDING;
        this.createdAt = now;
        this.nextAttemptAt = now;
    }

    public void sent(Instant now) {
        attempts++;
        status = EmailStatus.SENT;
        sentAt = now;
        lastError = null;
    }

    public void failed(Instant now, int maxAttempts) {
        attempts++;
        lastError = "SMTP_SEND_FAILED";
        status = attempts >= maxAttempts ? EmailStatus.FAILED : EmailStatus.PENDING;
        nextAttemptAt = now.plusSeconds(Math.min(300, 1L << Math.min(attempts, 8)));
    }

    public UUID getId() { return id; }
    public UUID getEventId() { return eventId; }
    public UUID getOrderId() { return orderId; }
    public String getRecipient() { return recipient; }
    public String getSubject() { return subject; }
    public String getBody() { return body; }
    public EmailStatus getStatus() { return status; }
    public int getAttempts() { return attempts; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getNextAttemptAt() { return nextAttemptAt; }
    public Instant getSentAt() { return sentAt; }
    public String getLastError() { return lastError; }
}
