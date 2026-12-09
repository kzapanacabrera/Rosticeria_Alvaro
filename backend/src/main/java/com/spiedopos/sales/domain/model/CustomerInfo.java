package com.spiedopos.sales.domain.model;

import java.util.Objects;

/**
 * Value Object representing customer details in an order.
 */
public record CustomerInfo(
        String name,
        String phone,
        String taxId
) {
    public static CustomerInfo anonymous() {
        return new CustomerInfo("Consumidor Final", null, "0");
    }

    public CustomerInfo {
        if (name == null || name.isBlank()) {
            name = "Consumidor Final";
        }
    }
}
