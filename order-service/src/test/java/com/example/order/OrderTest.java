package com.example.order;

import com.example.order.entity.Order;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import static org.assertj.core.api.Assertions.*;

class OrderTest {
    @Test
    void calculatesMoneyWithoutFloatingPointRounding() {
        var order = new Order(UUID.randomUUID(), "user@example.com", "Book", 3,
                new BigDecimal("0.10"), "USD", Instant.now());
        assertThat(order.getTotalAmount()).isEqualByComparingTo("0.30");
    }

    @Test
    void rejectsInvalidQuantityAndFractionalCents() {
        assertThatThrownBy(() -> new Order(UUID.randomUUID(), "user@example.com", "Book", 0,
                BigDecimal.ONE, "USD", Instant.now())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Order(UUID.randomUUID(), "user@example.com", "Book", 1,
                new BigDecimal("1.001"), "USD", Instant.now())).isInstanceOf(ArithmeticException.class);
    }
}
