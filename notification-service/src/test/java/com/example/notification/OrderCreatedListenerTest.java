package com.example.notification;

import com.example.contracts.OrderCreatedEvent;
import com.example.notification.exception.InvalidEventException;
import com.example.notification.messaging.OrderCreatedListener;
import com.example.notification.service.NotificationService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class OrderCreatedListenerTest {
    private final ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
    private final NotificationService service = mock(NotificationService.class);
    private ValidatorFactory factory;
    private OrderCreatedListener listener;

    @BeforeEach
    void setup() {
        factory = Validation.buildDefaultValidatorFactory();
        listener = new OrderCreatedListener(mapper, factory.getValidator(), service);
    }

    @AfterEach
    void close() { factory.close(); }

    @Test
    void rejectsMalformedNullAndUnsupportedEvents() throws Exception {
        for (String payload : new String[]{null, "null", "{broken", "{}"}) {
            assertThatThrownBy(() -> listener.consume(payload)).isInstanceOf(InvalidEventException.class);
        }
        String versionTwo = mapper.writeValueAsString(event(2));
        assertThatThrownBy(() -> listener.consume(versionTwo)).isInstanceOf(InvalidEventException.class);
        verifyNoInteractions(service);
    }

    @Test
    void acceptsValidatedEvent() throws Exception {
        var event = event(1);
        listener.consume(mapper.writeValueAsString(event));
        verify(service).register(event);
    }

    @Test
    void storageFailurePropagatesSoKafkaDoesNotAcknowledge() throws Exception {
        doThrow(new IllegalStateException("database down")).when(service).register(any());
        String payload = mapper.writeValueAsString(event(1));
        assertThatThrownBy(() -> listener.consume(payload)).isInstanceOf(IllegalStateException.class);
    }

    private OrderCreatedEvent event(int version) {
        return new OrderCreatedEvent(UUID.randomUUID(), version, UUID.randomUUID(), "user@example.com",
                "Book", 2, new BigDecimal("20.00"), "USD", Instant.now());
    }
}
