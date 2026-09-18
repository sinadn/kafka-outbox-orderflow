package com.example.order.service;

import com.example.contracts.OrderCreatedEvent;
import com.example.order.controller.CreateOrderRequest;
import com.example.order.controller.OrderResponse;
import com.example.order.entity.Order;
import com.example.order.exception.OrderNotFoundException;
import com.example.order.outbox.OutboxWriter;
import com.example.order.repository.OrderRepository;
import jakarta.validation.Valid;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.validation.annotation.Validated;
import java.time.Clock;
import java.util.UUID;

@Service
@Validated
public class OrderService {
    private final OrderRepository orders;
    private final OutboxWriter outbox;
    private final Clock clock;

    public OrderService(OrderRepository orders, OutboxWriter outbox, Clock clock) {
        this.orders = orders;
        this.outbox = outbox;
        this.clock = clock;
    }

    @Transactional
    public OrderResponse create(@Valid CreateOrderRequest request) {
        var order = new Order(UUID.randomUUID(), request.customerEmail(), request.productName(),
                request.quantity(), request.unitPrice(), request.currency(), clock.instant());
        orders.save(order);
        outbox.append(new OrderCreatedEvent(UUID.randomUUID(), OrderCreatedEvent.VERSION, order.getId(),
                order.getCustomerEmail(), order.getProductName(), order.getQuantity(),
                order.getTotalAmount(), order.getCurrency(), order.getCreatedAt()));
        return OrderResponse.from(order);
    }

    @Transactional(readOnly = true)
    public OrderResponse get(UUID id) {
        return orders.findById(id).map(OrderResponse::from).orElseThrow(() -> new OrderNotFoundException(id));
    }
}
