package com.example.order.outbox;

import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OutboxRelay {
    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);
    private final OutboxRepository repository;
    private final EventPublisher publisher;
    private final Clock clock;

    public OutboxRelay(OutboxRepository repository, EventPublisher publisher, Clock clock) {
        this.repository = repository;
        this.publisher = publisher;
        this.clock = clock;
    }

    @Transactional
    public boolean publishNext() {
        var next = repository.lockNext(clock.instant());
        if (next.isEmpty()) return false;
        var event = next.get();
        try {
            publisher.publish(event.getAggregateId(), event.getPayload());
        } catch (RuntimeException exception) {
            event.failed(clock.instant(), "KAFKA_UNAVAILABLE");
            log.warn("Outbox event {} will retry; attempt {}", event.getId(), event.getAttempts());
            return true;
        }
        event.published(clock.instant());
        // JPA persists the managed entity on commit; a failed commit leaves the row pending.
        return true;
    }
}
