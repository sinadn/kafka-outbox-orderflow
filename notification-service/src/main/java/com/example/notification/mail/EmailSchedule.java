package com.example.notification.mail;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.email.enabled", havingValue = "true", matchIfMissing = true)
public class EmailSchedule {
    private final EmailDeliveryService delivery;
    private final int batchSize;

    public EmailSchedule(EmailDeliveryService delivery,
                         @Value("${app.email.batch-size:20}") int batchSize) {
        if (batchSize < 1) throw new IllegalArgumentException("Email batch size must be positive");
        this.delivery = delivery;
        this.batchSize = batchSize;
    }

    @Scheduled(fixedDelayString = "${app.email.poll-delay-ms:1000}")
    public void scheduleEmailTask() {
        for (int i = 0; i < batchSize && !Thread.currentThread().isInterrupted(); i++) {
            if (!delivery.deliverNext()) break;
        }
    }
}
