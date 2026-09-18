package com.example.notification.repository;

import com.example.notification.entity.EmailNotification;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface EmailNotificationRepository extends JpaRepository<EmailNotification, UUID> {
    Optional<EmailNotification> findByOrderId(UUID orderId);

    // Atomic deduplication, including concurrent consumers. No exists-then-insert race.
    @Modifying
    @Query(value = """
            INSERT INTO email_notifications
                (id, event_id, order_id, recipient, subject, body, status, attempts, created_at, next_attempt_at)
            VALUES (:#{#email.id}, :#{#email.eventId}, :#{#email.orderId}, :#{#email.recipient},
                    :#{#email.subject}, :#{#email.body}, 'PENDING', 0, :#{#email.createdAt}, :#{#email.nextAttemptAt})
            ON CONFLICT DO NOTHING
            """, nativeQuery = true)
    int insertIfAbsent(@Param("email") EmailNotification email);

    @Query(value = """
            SELECT * FROM email_notifications
            WHERE status = 'PENDING' AND next_attempt_at <= :now
            ORDER BY created_at, id LIMIT 1 FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    Optional<EmailNotification> lockNext(Instant now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(value = """
            UPDATE email_notifications SET status = 'PENDING', attempts = 0,
                next_attempt_at = :now, last_error = NULL
            WHERE id = :id AND status = 'FAILED'
            """, nativeQuery = true)
    int retryFailed(UUID id, Instant now);
}
