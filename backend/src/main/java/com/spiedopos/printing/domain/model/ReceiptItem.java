package com.spiedopos.printing.domain.model;

import java.math.BigDecimal;

public record ReceiptItem(
        String name,
        int quantity,
        BigDecimal unitPrice,
        BigDecimal subtotal,
        String notes
) {}
