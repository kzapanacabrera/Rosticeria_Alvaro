package com.spiedopos.sales.application.dto;

import com.spiedopos.sales.domain.model.Order;
import com.spiedopos.sales.domain.model.OrderChannel;
import com.spiedopos.sales.domain.model.OrderStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record OrderResponseDto(
        UUID id,
        String orderNumber,
        OrderStatus status,
        OrderChannel channel,
        BigDecimal subtotal,
        BigDecimal discount,
        BigDecimal tax,
        BigDecimal total,
        String customerName,
        String customerPhone,
        String customerTaxId,
        String notes,
        Instant paidAt,
        Instant createdAt,
        Instant updatedAt,
        List<OrderItemResponseDto> items
) {
    public static OrderResponseDto fromDomain(Order order) {
        return new OrderResponseDto(
                order.getId(),
                order.getOrderNumber(),
                order.getStatus(),
                order.getChannel(),
                order.getSubtotal().getAmount(),
                order.getDiscount().getAmount(),
                order.getTax().getAmount(),
                order.getTotal().getAmount(),
                order.getCustomerInfo().name(),
                order.getCustomerInfo().phone(),
                order.getCustomerInfo().taxId(),
                order.getNotes(),
                order.getPaidAt(),
                order.getCreatedAt(),
                order.getUpdatedAt(),
                order.getItems().stream().map(OrderItemResponseDto::fromDomain).toList()
        );
    }
}
