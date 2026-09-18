package com.example.order.outbox;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.outbox.enabled", havingValue = "true", matchIfMissing = true)
public class OutboxSchedule {

    private final OutboxRelay outboxRelay;
    private final int batchSize;

    public OutboxSchedule(OutboxRelay outboxRelay,
                          @Value("${app.outbox.batch-size:20}") int batchSize) {
        if (batchSize < 1) throw new IllegalArgumentException("Outbox batch size must be positive");
        this.outboxRelay = outboxRelay;
        this.batchSize = batchSize;
    }


    @Scheduled(fixedDelayString = "${app.outbox.poll-delay-ms:2000}")
    public void scheduleOutboxTask() {
        for (int i = 0; i < batchSize && !Thread.currentThread().isInterrupted(); i++) {
            boolean published = outboxRelay.publishNext();
            if (!published) {
                break;
            }
        }
    }

}
