package com.spiedopos.sales.domain.event;

import com.spiedopos.sales.domain.model.OrderStatus;
import com.spiedopos.shared.domain.DomainEvent;

import java.time.Instant;
import java.util.UUID;

public record OrderStatusChangedEvent(
        UUID orderId,
        String orderNumber,
        OrderStatus previousStatus,
        OrderStatus newStatus,
        Instant occurredAt
) implements DomainEvent {
    public static OrderStatusChangedEvent of(UUID orderId, String orderNumber, OrderStatus previousStatus, OrderStatus newStatus) {
        return new OrderStatusChangedEvent(orderId, orderNumber, previousStatus, newStatus, Instant.now());
    }
}
