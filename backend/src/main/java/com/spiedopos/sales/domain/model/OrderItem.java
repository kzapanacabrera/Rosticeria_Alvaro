package com.spiedopos.sales.domain.model;

import com.spiedopos.shared.domain.Money;

import java.util.Objects;
import java.util.UUID;

public class OrderItem {

    private final UUID id;
    private final UUID productId;
    private final String productName;
    private final Money unitPrice;
    private int quantity;
    private Money subtotal;
    private String notes;

    public OrderItem(UUID id, UUID productId, String productName, Money unitPrice, int quantity, String notes) {
        if (productId == null) throw new IllegalArgumentException("Product ID cannot be null");
        if (productName == null || productName.isBlank()) throw new IllegalArgumentException("Product name cannot be blank");
        if (unitPrice == null || unitPrice.isNegative()) throw new IllegalArgumentException("Unit price must be positive");
        if (quantity <= 0) throw new IllegalArgumentException("Quantity must be greater than zero");

        this.id = id != null ? id : UUID.randomUUID();
        this.productId = productId;
        this.productName = productName;
        this.unitPrice = unitPrice;
        this.quantity = quantity;
        this.notes = notes;
        this.subtotal = unitPrice.multiply(quantity);
    }

    public static OrderItem create(UUID productId, String productName, Money unitPrice, int quantity, String notes) {
        return new OrderItem(UUID.randomUUID(), productId, productName, unitPrice, quantity, notes);
    }

    public void updateQuantity(int newQuantity) {
        if (newQuantity <= 0) {
            throw new IllegalArgumentException("Quantity must be greater than zero");
        }
        this.quantity = newQuantity;
        this.subtotal = this.unitPrice.multiply(newQuantity);
    }

    public UUID getId() {
        return id;
    }

    public UUID getProductId() {
        return productId;
    }

    public String getProductName() {
        return productName;
    }

    public Money getUnitPrice() {
        return unitPrice;
    }

    public int getQuantity() {
        return quantity;
    }

    public Money getSubtotal() {
        return subtotal;
    }

    public String getNotes() {
        return notes;
    }
}
