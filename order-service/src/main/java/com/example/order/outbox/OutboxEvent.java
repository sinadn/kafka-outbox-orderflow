package com.example.order.outbox;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "outbox_events")
public class OutboxEvent {
    @Id private UUID id;
    @Column(nullable = false) private UUID aggregateId;
    @Column(nullable = false, columnDefinition = "text") private String payload;
    @Column(nullable = false) private Instant createdAt;
    private Instant publishedAt;
    @Column(nullable = false) private int attempts;
    @Column(nullable = false) private Instant nextAttemptAt;
    private String lastError;

    protected OutboxEvent() { }

    public OutboxEvent(UUID id, UUID aggregateId, String payload, Instant createdAt) {
        this.id = id;
        this.aggregateId = aggregateId;
        this.payload = payload;
        this.createdAt = createdAt;
        this.nextAttemptAt = createdAt;
    }

    public void published(Instant now) {
        attempts++;
        publishedAt = now;
        lastError = null;
    }

    public void failed(Instant now, String errorCode) {
        long delaySeconds = 1L << Math.min((long) attempts + 1, 8);
        attempts++;
        lastError = errorCode;
        nextAttemptAt = now.plusSeconds(delaySeconds);
    }

    public String getLastError() { return lastError; }
    public UUID getId() { return id; }
    public UUID getAggregateId() { return aggregateId; }
    public String getPayload() { return payload; }
    public Instant getPublishedAt() { return publishedAt; }
    public int getAttempts() { return attempts; }
    public Instant getNextAttemptAt() { return nextAttemptAt; }
}
