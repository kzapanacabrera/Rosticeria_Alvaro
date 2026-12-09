package com.spiedopos.sales.application.dto;

import com.spiedopos.sales.domain.model.OrderItem;

import java.math.BigDecimal;
import java.util.UUID;

public record OrderItemResponseDto(
        UUID id,
        UUID productId,
        String productName,
        BigDecimal unitPrice,
        int quantity,
        BigDecimal subtotal,
        String notes
) {
    public static OrderItemResponseDto fromDomain(OrderItem item) {
        return new OrderItemResponseDto(
                item.getId(),
                item.getProductId(),
                item.getProductName(),
                item.getUnitPrice().getAmount(),
                item.getQuantity(),
                item.getSubtotal().getAmount(),
                item.getNotes()
        );
    }
}
