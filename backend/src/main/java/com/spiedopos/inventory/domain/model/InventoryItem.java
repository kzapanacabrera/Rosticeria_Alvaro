package com.spiedopos.inventory.domain.model;

import com.spiedopos.shared.domain.Money;

import java.math.BigDecimal;
import java.util.UUID;

public class InventoryItem {

    private final UUID id;
    private final String sku;
    private final String name;
    private final String unitOfMeasure;
    private BigDecimal currentStock;
    private final BigDecimal minimumStock;
    private final Money costPerUnit;

    public InventoryItem(UUID id, String sku, String name, String unitOfMeasure, BigDecimal currentStock, BigDecimal minimumStock, Money costPerUnit) {
        this.id = id != null ? id : UUID.randomUUID();
        this.sku = sku;
        this.name = name;
        this.unitOfMeasure = unitOfMeasure;
        this.currentStock = currentStock != null ? currentStock : BigDecimal.ZERO;
        this.minimumStock = minimumStock != null ? minimumStock : BigDecimal.ZERO;
        this.costPerUnit = costPerUnit != null ? costPerUnit : Money.ZERO;
    }

    public void adjustStock(BigDecimal delta) {
        this.currentStock = this.currentStock.add(delta);
    }

    public boolean isBelowMinimum() {
        return this.currentStock.compareTo(this.minimumStock) <= 0;
    }

    public UUID getId() {
        return id;
    }

    public String getSku() {
        return sku;
    }

    public String getName() {
        return name;
    }

    public String getUnitOfMeasure() {
        return unitOfMeasure;
    }

    public BigDecimal getCurrentStock() {
        return currentStock;
    }

    public BigDecimal getMinimumStock() {
        return minimumStock;
    }

    public Money getCostPerUnit() {
        return costPerUnit;
    }
}
