package com.example.order;

import com.example.order.outbox.KafkaEventPublisher;
import com.example.order.outbox.OutboxRelay;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import org.apache.kafka.clients.consumer.*;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@Testcontainers
@SpringBootTest(properties = "app.outbox.enabled=false")
class OutboxRelayIT {
    @Container static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17.6");
    @Container static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:3.9.1");

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
    }

    @Autowired JdbcTemplate jdbc;
    @Autowired OutboxRelay relay;
    @Autowired PlatformTransactionManager transactionManager;
    @MockitoSpyBean KafkaEventPublisher publisher;

    @BeforeEach
    void clear() {
        jdbc.update("DELETE FROM outbox_events");
        jdbc.update("DELETE FROM orders");
    }

    @Test
    void retriesPersistedFailureThenPublishesTheOriginalPayloadToKafka() {
        UUID orderId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        String payload = "{\"eventId\":\"" + eventId + "\",\"orderId\":\"" + orderId + "\"}";
        enqueue(eventId, orderId, payload);
        doThrow(new IllegalStateException("broker down")).doCallRealMethod()
                .when(publisher).publish(orderId, payload);

        assertThat(relay.publishNext()).isTrue();
        var failed = jdbc.queryForMap("SELECT * FROM outbox_events WHERE id = ?", eventId);
        assertThat(failed.get("published_at")).isNull();
        assertThat(failed.get("attempts")).isEqualTo(1);
        assertThat(failed.get("last_error")).isEqualTo("KAFKA_UNAVAILABLE");
        assertThat(jdbc.queryForObject("SELECT next_attempt_at > CURRENT_TIMESTAMP FROM outbox_events WHERE id = ?",
                Boolean.class, eventId)).isTrue();
        jdbc.update("UPDATE outbox_events SET next_attempt_at = CURRENT_TIMESTAMP - INTERVAL '1 second' WHERE id = ?", eventId);

        Properties properties = new Properties();
        properties.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers());
        properties.put(ConsumerConfig.GROUP_ID_CONFIG, "scheduler-it-" + UUID.randomUUID());
        properties.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        properties.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, "false");
        try (var consumer = new KafkaConsumer<>(properties, new StringDeserializer(), new StringDeserializer())) {
            consumer.subscribe(List.of("orders.created.v1"));
            assertThat(relay.publishNext()).isTrue();
            ConsumerRecord<String, String> received = null;
            long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
            while (received == null && System.nanoTime() < deadline) {
                for (var record : consumer.poll(Duration.ofMillis(500))) {
                    if (orderId.toString().equals(record.key())) received = record;
                }
            }
            assertThat(received).isNotNull();
            assertThat(received.value()).isEqualTo(payload);
        }
        var sent = jdbc.queryForMap("SELECT * FROM outbox_events WHERE id = ?", eventId);
        assertThat(sent.get("published_at")).isNotNull();
        assertThat(sent.get("attempts")).isEqualTo(2);
        assertThat(sent.get("last_error")).isNull();
        assertThat(relay.publishNext()).isFalse();
    }

    @Test
    void skipsPublishedAndNotYetDueRows() {
        UUID published = UUID.randomUUID();
        UUID future = UUID.randomUUID();
        enqueue(published, UUID.randomUUID(), "{}");
        enqueue(future, UUID.randomUUID(), "{}");
        jdbc.update("UPDATE outbox_events SET published_at = CURRENT_TIMESTAMP WHERE id = ?", published);
        jdbc.update("UPDATE outbox_events SET next_attempt_at = CURRENT_TIMESTAMP + INTERVAL '1 hour' WHERE id = ?", future);
        assertThat(relay.publishNext()).isFalse();
        verifyNoInteractions(publisher);
    }

    @Test
    void concurrentWorkerSkipsTheRowAlreadyBeingSent() throws Exception {
        UUID eventId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        enqueue(eventId, orderId, "{}");
        var sending = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        doAnswer(invocation -> {
            sending.countDown();
            if (!release.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("Timed out");
            return null;
        }).when(publisher).publish(orderId, "{}");
        var workers = Executors.newFixedThreadPool(2);
        try {
            var first = workers.submit(relay::publishNext);
            assertThat(sending.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(workers.submit(relay::publishNext).get(5, TimeUnit.SECONDS)).isFalse();
            release.countDown();
            assertThat(first.get(5, TimeUnit.SECONDS)).isTrue();
            verify(publisher, times(1)).publish(orderId, "{}");
        } finally {
            release.countDown();
            workers.shutdownNow();
        }
    }

    @Test
    void rollbackAfterSendLeavesEventPendingForRetry() {
        UUID eventId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        enqueue(eventId, orderId, "{}");
        doNothing().when(publisher).publish(orderId, "{}");
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            assertThat(relay.publishNext()).isTrue();
            status.setRollbackOnly();
        });
        var row = jdbc.queryForMap("SELECT * FROM outbox_events WHERE id = ?", eventId);
        assertThat(row.get("published_at")).isNull();
        assertThat(row.get("attempts")).isEqualTo(0);
        assertThat(relay.publishNext()).isTrue();
        verify(publisher, times(2)).publish(orderId, "{}");
    }

    private void enqueue(UUID eventId, UUID orderId, String payload) {
        jdbc.update("""
                INSERT INTO orders (id, customer_email, product_name, quantity, unit_price, total_amount, currency, created_at)
                VALUES (?, 'user@example.com', 'Book', 2, 10.00, 20.00, 'USD', CURRENT_TIMESTAMP)
                """, orderId);
        jdbc.update("""
                INSERT INTO outbox_events (id, aggregate_id, payload, created_at, next_attempt_at)
                VALUES (?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
                """, eventId, orderId, payload);
    }
}
