package com.spiedopos.delivery.domain.model;

import java.math.BigDecimal;
import java.util.List;

public record DeliveryOrderPayload(
        String externalOrderId,
        DeliveryPartner partner,
        String customerName,
        String customerPhone,
        String deliveryAddress,
        List<DeliveryItemPayload> items,
        BigDecimal totalAmount,
        String specialInstructions
) {
    public record DeliveryItemPayload(
            String externalItemId,
            String name,
            int quantity,
            BigDecimal unitPrice,
            String notes
    ) {}
}
