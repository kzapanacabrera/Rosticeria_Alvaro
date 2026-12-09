package com.spiedopos.sales.application.dto;

import com.spiedopos.sales.domain.model.OrderStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateOrderStatusCommand(
        @NotNull(message = "newStatus is required")
        OrderStatus newStatus,

        String reason
) {}
