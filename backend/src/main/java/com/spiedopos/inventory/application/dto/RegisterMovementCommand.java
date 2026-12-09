package com.spiedopos.inventory.application.dto;

import com.spiedopos.inventory.domain.model.MovementType;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.util.UUID;

public record RegisterMovementCommand(
        @NotNull(message = "inventoryItemId is required")
        UUID inventoryItemId,

        @NotNull(message = "movementType is required")
        MovementType movementType,

        @NotNull(message = "quantity is required")
        BigDecimal quantity,

        String reason,
        String referenceId
) {}
