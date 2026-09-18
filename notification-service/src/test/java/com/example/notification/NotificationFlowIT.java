package com.example.notification;

import com.example.contracts.OrderCreatedEvent;
import com.example.notification.entity.EmailStatus;
import com.example.notification.exception.NotificationStateException;
import com.example.notification.mail.*;
import com.example.notification.repository.EmailNotificationRepository;
import com.example.notification.service.NotificationService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.consumer.*;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import static org.assertj.core.api.Assertions.*;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.*;

@Testcontainers
@SpringBootTest(properties = {"app.email.enabled=false", "app.email.max-attempts=1"})
class NotificationFlowIT {
    @Container static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17.6");
    @Container static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:3.9.1");

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
    }

    @Autowired NotificationService service;
    @Autowired EmailNotificationRepository repository;
    @Autowired EmailDeliveryService delivery;
    @Autowired KafkaTemplate<String, String> kafka;
    @Autowired ObjectMapper mapper;
    @MockitoBean EmailSender sender;

    @BeforeEach
    void clear() { repository.deleteAll(); }

    @Test
    void concurrentDuplicateRegistrationCreatesExactlyOneEmail() throws Exception {
        var event = event();
        ExecutorService workers = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            Callable<Void> register = () -> { start.await(); service.register(event); return null; };
            Future<Void> first = workers.submit(register);
            Future<Void> second = workers.submit(register);
            start.countDown();
            first.get(10, TimeUnit.SECONDS);
            second.get(10, TimeUnit.SECONDS);
        } finally {
            workers.shutdownNow();
        }
        assertThat(repository.count()).isEqualTo(1);
        assertThat(service.getByOrder(event.orderId()).status()).isEqualTo(EmailStatus.PENDING);
    }

    @Test
    void duplicateKafkaEventsAreConsumedAndOnlyOneEmailIsSent() throws Exception {
        var event = event();
        String payload = mapper.writeValueAsString(event);
        kafka.send("orders.created.v1", event.orderId().toString(), payload).get(10, TimeUnit.SECONDS);
        kafka.send("orders.created.v1", event.orderId().toString(), payload).get(10, TimeUnit.SECONDS);
        // A marker on the same partition proves both prior records were processed.
        var marker = event();
        kafka.send("orders.created.v1", event.orderId().toString(), mapper.writeValueAsString(marker)).get(10, TimeUnit.SECONDS);
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
                assertThat(repository.findByOrderId(marker.orderId())).isPresent());
        assertThat(repository.count()).isEqualTo(2);
        delivery.deliverNext();
        delivery.deliverNext();
        assertThat(service.getByOrder(event.orderId()).status()).isEqualTo(EmailStatus.SENT);
        verify(sender, times(1)).send(eq(service.getByOrder(event.orderId()).id()), anyString(), anyString(), anyString());
    }

    @Test
    void malformedRecordReachesDeadLetterTopic() throws Exception {
        String invalid = "invalid-json-" + UUID.randomUUID();
        Properties properties = new Properties();
        properties.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA.getBootstrapServers());
        properties.put(ConsumerConfig.GROUP_ID_CONFIG, "dlt-it-" + UUID.randomUUID());
        properties.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        properties.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, "false");
        try (var consumer = new KafkaConsumer<>(properties, new StringDeserializer(), new StringDeserializer())) {
            consumer.subscribe(List.of("orders.created.v1.DLT"));
            kafka.send("orders.created.v1", "invalid", invalid).get(10, TimeUnit.SECONDS);
            boolean found = false;
            long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
            while (!found && System.nanoTime() < deadline) {
                for (var record : consumer.poll(Duration.ofMillis(500))) {
                    if (invalid.equals(record.value())) found = true;
                }
            }
            assertThat(found).isTrue();
        }
        assertThat(repository.count()).isZero();
    }

    @Test
    void deliveryFailurePersistsAndManualRetryCanSucceed() {
        var event = event();
        service.register(event);
        UUID id = service.getByOrder(event.orderId()).id();
        doThrow(new IllegalStateException("SMTP unavailable")).when(sender).send(any(), anyString(), anyString(), anyString());
        delivery.deliverNext();
        assertThat(service.get(id).status()).isEqualTo(EmailStatus.FAILED);
        assertThat(service.get(id).attempts()).isEqualTo(1);
        reset(sender);
        service.retry(id);
        delivery.deliverNext();
        assertThat(service.get(id).status()).isEqualTo(EmailStatus.SENT);
        assertThatThrownBy(() -> service.retry(id)).isInstanceOf(NotificationStateException.class);
    }

    @Test
    void secondWorkerSkipsEmailLockedByFirstWorker() throws Exception {
        service.register(event());
        var sending = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        doAnswer(invocation -> {
            sending.countDown();
            if (!release.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("Timed out");
            return null;
        }).when(sender).send(any(), anyString(), anyString(), anyString());
        ExecutorService worker = Executors.newSingleThreadExecutor();
        try {
            Future<Boolean> first = worker.submit(delivery::deliverNext);
            assertThat(sending.await(10, TimeUnit.SECONDS)).isTrue();
            assertThat(delivery.deliverNext()).isFalse();
            release.countDown();
            assertThat(first.get(10, TimeUnit.SECONDS)).isTrue();
            verify(sender, times(1)).send(any(), anyString(), anyString(), anyString());
        } finally {
            release.countDown();
            worker.shutdownNow();
        }
    }

    private OrderCreatedEvent event() {
        return new OrderCreatedEvent(UUID.randomUUID(), 1, UUID.randomUUID(), "user@example.com", "Book", 2,
                new BigDecimal("20.00"), "USD", Instant.now());
    }
}
