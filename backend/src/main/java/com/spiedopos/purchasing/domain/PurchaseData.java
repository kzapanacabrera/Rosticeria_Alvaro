package com.spiedopos.purchasing.domain;

import java.math.BigDecimal;
import java.time.*;
import java.util.List;

public final class PurchaseData {
  private PurchaseData() {}

  public record LineInput(
      String ingredientId,
      String presentationId,
      String quantity,
      String unitPrice,
      String factor,
      String lineTotal) {
    public LineInput(
        String ingredientId,
        String presentationId,
        String quantity,
        String unitPrice,
        String factor) {
      this(ingredientId, presentationId, quantity, unitPrice, factor, null);
    }
  }

  public record Input(
      String operationId, String document, LocalDate date, String notes, List<LineInput> lines) {}

  public record Line(
      long id,
      long ingredientId,
      String name,
      String unit,
      String presentation,
      BigDecimal quantity,
      BigDecimal factor,
      BigDecimal baseQuantity,
      BigDecimal unitPrice,
      BigDecimal total,
      boolean addsInventory) {}

  public record Receipt(
      long id,
      long branchId,
      String document,
      LocalDate date,
      Instant receivedAt,
      String notes,
      BigDecimal total,
      List<Line> lines) {}

  public record Summary(
      long id, String document, LocalDate date, Instant receivedAt, BigDecimal total) {}

  public record Page(List<Summary> items, int page, int size, long total) {}
}
