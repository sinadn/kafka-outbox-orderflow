package com.example.order.entity;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "orders")
public class Order {
    @Id private UUID id;
    @Column(nullable = false, length = 254)
    private String customerEmail;
    @Column(nullable = false, length = 200)
    private String productName;
    @Column(nullable = false)
    private int quantity;
    @Column(nullable = false, precision = 11, scale = 2)
    private BigDecimal unitPrice;
    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal totalAmount;
    @Column(nullable = false, length = 3)
    private String currency;
    @Column(nullable = false)
    private Instant createdAt;

    protected Order() { }

    public Order(UUID id, String customerEmail, String productName, int quantity,
                 BigDecimal unitPrice, String currency, Instant createdAt) {
        if (quantity < 1 || quantity > 1000 || unitPrice == null || unitPrice.signum() <= 0
                || unitPrice.compareTo(new BigDecimal("999999999.99")) > 0) {
            throw new IllegalArgumentException("Invalid quantity or unit price");
        }
        this.id = id;
        this.customerEmail = customerEmail;
        this.productName = productName;
        this.quantity = quantity;
        this.unitPrice = unitPrice.setScale(2, RoundingMode.UNNECESSARY);
        this.totalAmount = this.unitPrice.multiply(BigDecimal.valueOf(quantity));
        this.currency = currency;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public String getCustomerEmail() { return customerEmail; }
    public String getProductName() { return productName; }
    public int getQuantity() { return quantity; }
    public BigDecimal getUnitPrice() { return unitPrice; }
    public BigDecimal getTotalAmount() { return totalAmount; }
    public String getCurrency() { return currency; }
    public Instant getCreatedAt() { return createdAt; }
}
