package com.example.order;

import com.example.order.outbox.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class OutboxRelayTest {
    private final Instant now = Instant.parse("2026-01-01T00:00:00Z");
    private final OutboxRepository repository = mock(OutboxRepository.class);
    private final EventPublisher publisher = mock(EventPublisher.class);
    private final OutboxRelay relay = new OutboxRelay(repository, publisher, Clock.fixed(now, ZoneOffset.UTC));
    private final OutboxEvent event = new OutboxEvent(UUID.randomUUID(), UUID.randomUUID(), "{}", now);

    @Test
    void marksPublishedOnlyAfterSuccessfulSend() {
        when(repository.lockNext(now)).thenReturn(Optional.of(event));
        doAnswer(invocation -> {
            assertThat(event.getPublishedAt()).isNull();
            return null;
        }).when(publisher).publish(event.getAggregateId(), event.getPayload());
        assertThat(relay.publishNext()).isTrue();
        assertThat(event.getPublishedAt()).isEqualTo(now);
        assertThat(event.getAttempts()).isEqualTo(1);
    }

    @Test
    void failedPublishRemainsPendingAndSchedulesRetry() {
        when(repository.lockNext(now)).thenReturn(Optional.of(event));
        doThrow(new IllegalStateException("broker down")).when(publisher).publish(any(), anyString());
        assertThat(relay.publishNext()).isTrue();
        assertThat(event.getPublishedAt()).isNull();
        assertThat(event.getAttempts()).isEqualTo(1);
        assertThat(event.getNextAttemptAt()).isEqualTo(now.plusSeconds(2));
        assertThat(event.getLastError()).isEqualTo("KAFKA_UNAVAILABLE");
    }

    @Test
    void retryDelayRemainsCappedAfterManyFailures() {
        for (int i = 0; i < 100; i++) event.failed(now, "KAFKA_UNAVAILABLE");
        assertThat(event.getNextAttemptAt()).isEqualTo(now.plusSeconds(256));
    }

    @Test
    void successfulRetryClearsThePreviousFailure() {
        event.failed(now.minusSeconds(10), "KAFKA_UNAVAILABLE");
        when(repository.lockNext(now)).thenReturn(Optional.of(event));
        relay.publishNext();
        assertThat(event.getPublishedAt()).isEqualTo(now);
        assertThat(event.getAttempts()).isEqualTo(2);
        assertThat(event.getLastError()).isNull();
        verify(publisher).publish(event.getAggregateId(), event.getPayload());
    }

    @Test
    void emptyQueueDoesNotPublish() {
        when(repository.lockNext(now)).thenReturn(Optional.empty());
        assertThat(relay.publishNext()).isFalse();
        verifyNoInteractions(publisher);
    }
}
