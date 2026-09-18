package com.example.notification;

import com.example.notification.entity.*;
import com.example.notification.mail.*;
import com.example.notification.repository.EmailNotificationRepository;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class EmailDeliveryServiceTest {
    private final Instant now = Instant.parse("2026-01-01T00:00:00Z");
    private final EmailNotificationRepository repository = mock(EmailNotificationRepository.class);
    private final EmailSender sender = mock(EmailSender.class);
    private final EmailDeliveryService delivery = new EmailDeliveryService(repository, sender,
            Clock.fixed(now, ZoneOffset.UTC), 2);
    private final EmailNotification email = new EmailNotification(UUID.randomUUID(), UUID.randomUUID(),
            UUID.randomUUID(), "user@example.com", "Order confirmation", "Order details", now);

    @Test
    void successfulDeliveryIsMarkedSent() {
        when(repository.lockNext(now)).thenReturn(Optional.of(email));
        delivery.deliverNext();
        verify(sender).send(email.getId(), email.getRecipient(), email.getSubject(), email.getBody());
        assertThat(email.getStatus()).isEqualTo(EmailStatus.SENT);
        assertThat(email.getSentAt()).isEqualTo(now);
    }

    @Test
    void smtpFailureRetriesThenMovesToFailedWithoutLosingEmail() {
        when(repository.lockNext(now)).thenReturn(Optional.of(email));
        doThrow(new IllegalStateException("smtp down")).when(sender).send(any(), anyString(), anyString(), anyString());
        delivery.deliverNext();
        assertThat(email.getStatus()).isEqualTo(EmailStatus.PENDING);
        assertThat(email.getNextAttemptAt()).isEqualTo(now.plusSeconds(2));
        delivery.deliverNext();
        assertThat(email.getStatus()).isEqualTo(EmailStatus.FAILED);
        assertThat(email.getAttempts()).isEqualTo(2);
        assertThat(email.getSentAt()).isNull();
        assertThat(email.getBody()).isEqualTo("Order details");
    }

    @Test
    void emptyQueueDoesNotCallSmtp() {
        when(repository.lockNext(now)).thenReturn(Optional.empty());
        assertThat(delivery.deliverNext()).isFalse();
        verifyNoInteractions(sender);
    }
}
