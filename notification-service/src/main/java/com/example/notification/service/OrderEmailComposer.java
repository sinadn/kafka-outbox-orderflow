package com.example.notification.service;

import com.example.contracts.OrderCreatedEvent;
import com.example.notification.entity.EmailNotification;
import org.springframework.stereotype.Component;
import java.time.Instant;
import java.util.UUID;

@Component
public class OrderEmailComposer {
    public EmailNotification compose(OrderCreatedEvent event, Instant now) {
        String body = """
                Your order has been registered.

                Order: %s
                Product: %s
                Quantity: %d
                Total: %s %s
                """.formatted(event.orderId(), event.productName(), event.quantity(),
                event.totalAmount().toPlainString(), event.currency());
        return new EmailNotification(UUID.randomUUID(), event.eventId(), event.orderId(),
                event.customerEmail(), "Order confirmation - " + event.orderId(), body, now);
    }
}
