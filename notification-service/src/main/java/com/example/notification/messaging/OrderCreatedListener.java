package com.example.notification.messaging;

import com.example.contracts.OrderCreatedEvent;
import com.example.notification.exception.InvalidEventException;
import com.example.notification.service.NotificationService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validator;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Component;

@Component
public class OrderCreatedListener {
    private final ObjectMapper mapper;
    private final Validator validator;
    private final NotificationService service;

    public OrderCreatedListener(ObjectMapper mapper, Validator validator, NotificationService service) {
        this.mapper = mapper;
        this.validator = validator;
        this.service = service;
    }

    @KafkaListener(topics = "${app.kafka.order-created-topic}")
    public void consume(@Payload(required = false) String payload) {
        OrderCreatedEvent event;
        if (payload == null) throw new InvalidEventException("Null event");
        try {
            event = mapper.readValue(payload, OrderCreatedEvent.class);
        } catch (JsonProcessingException exception) {
            throw new InvalidEventException("Malformed order event");
        }
        if (event == null || !validator.validate(event).isEmpty()) {
            throw new InvalidEventException("Invalid order event or unsupported schema version");
        }
        // The proxied service commits its DB transaction BEFORE the listener returns / offset commits.
        service.register(event);
    }
}
