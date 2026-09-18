package com.example.contracts;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record OrderCreatedEvent(
        @NotNull UUID eventId,
        @Min(1) @Max(1) int schemaVersion,
        @NotNull UUID orderId,
        @NotBlank @Email @Size(max = 254) String customerEmail,
        @NotBlank @Size(max = 200) String productName,
        @Min(1) @Max(1000) int quantity,
        @NotNull @DecimalMin("0.01") @Digits(integer = 13, fraction = 2) BigDecimal totalAmount,
        @NotBlank @Pattern(regexp = "[A-Z]{3}") String currency,
        @NotNull Instant occurredAt) {
    public static final int VERSION = 1;
}
