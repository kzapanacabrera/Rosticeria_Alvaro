package com.spiedopos.sales.domain.event;

import com.spiedopos.sales.domain.model.Order;
import com.spiedopos.shared.domain.DomainEvent;

import java.time.Instant;
import java.util.UUID;

public record OrderCreatedEvent(
        UUID orderId,
        String orderNumber,
        Order order,
        Instant occurredAt
) implements DomainEvent {
    public static OrderCreatedEvent from(Order order) {
        return new OrderCreatedEvent(order.getId(), order.getOrderNumber(), order, Instant.now());
    }
}
