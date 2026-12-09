package com.spiedopos.sales.application.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.util.UUID;

public record CreateOrderItemCommand(
        @NotNull(message = "productId is required")
        UUID productId,

        @NotBlank(message = "productName is required")
        String productName,

        @NotNull(message = "unitPrice is required")
        @DecimalMin(value = "0.0", inclusive = false, message = "unitPrice must be greater than 0")
        BigDecimal unitPrice,

        @Min(value = 1, message = "quantity must be at least 1")
        int quantity,

        String notes
) {}
