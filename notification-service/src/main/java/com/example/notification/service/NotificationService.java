package com.example.notification.service;

import com.example.contracts.OrderCreatedEvent;
import com.example.notification.controller.NotificationResponse;
import com.example.notification.exception.NotificationNotFoundException;
import com.example.notification.exception.NotificationStateException;
import com.example.notification.repository.EmailNotificationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Clock;
import java.util.UUID;

@Service
public class NotificationService {
    private final EmailNotificationRepository repository;
    private final OrderEmailComposer composer;
    private final Clock clock;

    public NotificationService(EmailNotificationRepository repository, OrderEmailComposer composer, Clock clock) {
        this.repository = repository;
        this.composer = composer;
        this.clock = clock;
    }

    @Transactional
    public void register(OrderCreatedEvent event) {
        repository.insertIfAbsent(composer.compose(event, clock.instant()));
    }

    @Transactional(readOnly = true)
    public NotificationResponse get(UUID id) {
        return repository.findById(id).map(NotificationResponse::from)
                .orElseThrow(() -> new NotificationNotFoundException(id));
    }

    @Transactional(readOnly = true)
    public NotificationResponse getByOrder(UUID orderId) {
        return repository.findByOrderId(orderId).map(NotificationResponse::from)
                .orElseThrow(() -> new NotificationNotFoundException(orderId));
    }

    @Transactional
    public NotificationResponse retry(UUID id) {
        if (repository.retryFailed(id, clock.instant()) == 0) {
            if (!repository.existsById(id)) throw new NotificationNotFoundException(id);
            throw new NotificationStateException("Only FAILED notifications can be retried");
        }
        return get(id);
    }
}
