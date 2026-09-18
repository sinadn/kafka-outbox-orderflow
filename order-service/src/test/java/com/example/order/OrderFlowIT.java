package com.example.order;

import com.example.contracts.OrderCreatedEvent;
import com.example.order.controller.CreateOrderRequest;
import com.example.order.outbox.*;
import com.example.order.repository.OrderRepository;
import com.example.order.service.OrderService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

@Testcontainers
@SpringBootTest(properties = {"app.outbox.enabled=false", "spring.kafka.admin.auto-create=false"})
class OrderFlowIT {
    @Container static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:17.6");

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired OrderService service;
    @Autowired OrderRepository orders;
    @Autowired OutboxRepository outbox;
    @Autowired ObjectMapper mapper;
    @MockitoSpyBean OutboxWriter writer;

    @BeforeEach
    void clear() {
        outbox.deleteAll();
        orders.deleteAll();
    }

    @Test
    void orderAndOutboxCommitWithoutKafkaOrScheduler() throws Exception {
        var order = service.create(request());
        assertThat(orders.count()).isEqualTo(1);
        assertThat(outbox.count()).isEqualTo(1);
        var queued = outbox.findAll().get(0);
        assertThat(queued.getPublishedAt()).isNull();
        assertThat(queued.getAttempts()).isZero();
        var event = mapper.readValue(queued.getPayload(), OrderCreatedEvent.class);
        assertThat(event.eventId()).isEqualTo(queued.getId());
        assertThat(event.orderId()).isEqualTo(order.id());
        assertThat(event.totalAmount()).isEqualByComparingTo("20.00");
    }

    @Test
    void failureAfterWritingOutboxRollsBackBothTables() {
        doAnswer(invocation -> {
            invocation.callRealMethod();
            outbox.flush();
            throw new IllegalStateException("Simulated failure before commit");
        }).when(writer).append(any());
        assertThatThrownBy(() -> service.create(request())).isInstanceOf(IllegalStateException.class);
        assertThat(orders.count()).isZero();
        assertThat(outbox.count()).isZero();
    }

    private CreateOrderRequest request() {
        return new CreateOrderRequest("user@example.com", "Book", 2, new BigDecimal("10.00"), "USD");
    }
}
