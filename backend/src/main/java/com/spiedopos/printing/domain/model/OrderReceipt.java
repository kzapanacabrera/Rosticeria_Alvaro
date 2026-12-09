package com.spiedopos.printing.domain.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record OrderReceipt(
        ReceiptHeader header,
        String orderNumber,
        String channel,
        String customerName,
        String customerTaxId,
        List<ReceiptItem> items,
        BigDecimal subtotal,
        BigDecimal discount,
        BigDecimal total,
        Instant issueTime,
        String cashierName,
        String footerMessage
) {
    public static OrderReceipt create(
            String orderNumber,
            String channel,
            String customerName,
            String customerTaxId,
            List<ReceiptItem> items,
            BigDecimal subtotal,
            BigDecimal discount,
            BigDecimal total
    ) {
        return new OrderReceipt(
                ReceiptHeader.defaultBettyHeader(),
                orderNumber,
                channel,
                customerName != null ? customerName : "Consumidor Final",
                customerTaxId != null ? customerTaxId : "0",
                items,
                subtotal,
                discount,
                total,
                Instant.now(),
                "Caja Principal",
                "¡Gracias por su preferencia! Vuelva pronto."
        );
    }
}
