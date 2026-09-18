package com.example.order;

import com.example.order.outbox.KafkaEventPublisher;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@SuppressWarnings("unchecked")
class KafkaEventPublisherTest {
    private final KafkaTemplate<String, String> kafka = mock(KafkaTemplate.class);
    private final KafkaEventPublisher publisher = new KafkaEventPublisher(kafka, "orders.created.v1");
    private final UUID orderId = UUID.randomUUID();

    @Test
    void waitsForAcknowledgementWithOriginalKeyAndPayload() throws Exception {
        CompletableFuture<SendResult<String, String>> result = mock(CompletableFuture.class);
        when(kafka.send("orders.created.v1", orderId.toString(), "payload")).thenReturn(result);
        publisher.publish(orderId, "payload");
        verify(result).get(12, TimeUnit.SECONDS);
    }

    @Test
    void propagatesFailedAcknowledgement() {
        when(kafka.send(anyString(), anyString(), anyString())).thenReturn(
                CompletableFuture.failedFuture(new IllegalStateException("broker unavailable")));
        assertThatThrownBy(() -> publisher.publish(orderId, "payload"))
                .isInstanceOf(IllegalStateException.class).hasMessage("Kafka publish failed");
    }

    @Test
    void preservesInterruptionSoPollingStops() throws Exception {
        CompletableFuture<SendResult<String, String>> result = mock(CompletableFuture.class);
        when(kafka.send(anyString(), anyString(), anyString())).thenReturn(result);
        when(result.get(12, TimeUnit.SECONDS)).thenThrow(new InterruptedException());
        try {
            assertThatThrownBy(() -> publisher.publish(orderId, "payload"))
                    .isInstanceOf(IllegalStateException.class).hasMessage("Kafka publish interrupted");
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }
    }
}
