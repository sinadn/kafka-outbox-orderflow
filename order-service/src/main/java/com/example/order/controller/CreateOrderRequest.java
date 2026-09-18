package com.example.order.controller;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;

public record CreateOrderRequest(
        @NotBlank @Email @Size(max = 254) String customerEmail,
        @NotBlank @Size(max = 200) String productName,
        @Min(1) @Max(1000) int quantity,
        @NotNull @DecimalMin("0.01") @DecimalMax("999999999.99")
        @Digits(integer = 9, fraction = 2) BigDecimal unitPrice,
        @NotBlank @Pattern(regexp = "[A-Z]{3}") String currency) {
}
