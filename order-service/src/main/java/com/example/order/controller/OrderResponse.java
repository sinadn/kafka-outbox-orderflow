package com.example.order.controller;

import com.example.order.entity.Order;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record OrderResponse(UUID id, String customerEmail, String productName, int quantity,
                            BigDecimal unitPrice, BigDecimal totalAmount, String currency, Instant createdAt) {
    public static OrderResponse from(Order order) {
        return new OrderResponse(order.getId(), order.getCustomerEmail(), order.getProductName(),
                order.getQuantity(), order.getUnitPrice(), order.getTotalAmount(), order.getCurrency(), order.getCreatedAt());
    }
}
