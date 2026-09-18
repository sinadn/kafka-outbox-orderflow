package com.example.order.outbox;

import java.util.UUID;


public interface EventPublisher {
    void publish(UUID orderId, String payload);
}
