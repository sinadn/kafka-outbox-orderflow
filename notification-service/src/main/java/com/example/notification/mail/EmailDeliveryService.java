package com.example.notification.mail;

import com.example.notification.repository.EmailNotificationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Clock;

@Service
public class EmailDeliveryService {
    private static final Logger log = LoggerFactory.getLogger(EmailDeliveryService.class);
    private final EmailNotificationRepository repository;
    private final EmailSender sender;
    private final Clock clock;
    private final int maxAttempts;

    public EmailDeliveryService(EmailNotificationRepository repository, EmailSender sender, Clock clock,
                                @Value("${app.email.max-attempts:5}") int maxAttempts) {
        if (maxAttempts < 1) throw new IllegalArgumentException("max-attempts must be positive");
        this.repository = repository;
        this.sender = sender;
        this.clock = clock;
        this.maxAttempts = maxAttempts;
    }

    @Transactional
    public boolean deliverNext() {
        var next = repository.lockNext(clock.instant());
        if (next.isEmpty()) return false;
        var email = next.get();
        try {
            sender.send(email.getId(), email.getRecipient(), email.getSubject(), email.getBody());
            email.sent(clock.instant());
        } catch (RuntimeException exception) {
            email.failed(clock.instant(), maxAttempts);
            log.warn("Email {} send failed; attempt {}, status {}", email.getId(), email.getAttempts(), email.getStatus());
        }
        return true;
    }
}
