package com.spiedopos.inventory.domain.stock;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class StockData {
  private StockData() {}

  public record Item(
      long id,
      String name,
      String category,
      String unit,
      String nature,
      String imageUrl,
      BigDecimal available,
      BigDecimal minimum,
      boolean configured,
      Instant updatedAt,
      boolean canInitialize,
      BigDecimal averageCost,
      Boolean costKnown,
      String stockControl) {}

  public record Page(List<Item> items, int page, int size, long total, boolean canManageCatalog) {}

  public record Opening(
      String operationId,
      String ingredientId,
      String quantity,
      String unitCost,
      String reason,
      Boolean costKnown) {
    public Opening(
        String operationId, String ingredientId, String quantity, String unitCost, String reason) {
      this(operationId, ingredientId, quantity, unitCost, reason, null);
    }
  }

  public record Entry(long id, BigDecimal available) {}
}
