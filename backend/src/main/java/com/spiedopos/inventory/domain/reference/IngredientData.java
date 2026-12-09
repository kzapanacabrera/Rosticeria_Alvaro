package com.spiedopos.inventory.domain.reference;

import java.time.Instant;
import java.util.List;

public final class IngredientData {
  private IngredientData() {}

  public record Choice(long id, String name, String symbol, boolean decimals) {}

  public record Ingredient(
      long id,
      String code,
      String name,
      String description,
      long categoryId,
      String categoryName,
      long unitId,
      String unit,
      String nature,
      boolean active,
      String imageUrl,
      Instant revision,
      boolean costPending,
      String stockControl) {}

  public record Input(
      String code,
      String name,
      String description,
      String categoryId,
      String unitId,
      String nature,
      Boolean active,
      Instant revision,
      @com.fasterxml.jackson.annotation.JsonInclude(
              com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
          String stockControl) {
    public Input(
        String code,
        String name,
        String description,
        String categoryId,
        String unitId,
        String nature,
        Boolean active,
        Instant revision) {
      this(code, name, description, categoryId, unitId, nature, active, revision, null);
    }
  }

  public record Page(List<Ingredient> items, int page, int size, long total) {}

  public record Options(List<Choice> categories, List<Choice> units) {}

  public record CategoryInput(String name) {}
}
