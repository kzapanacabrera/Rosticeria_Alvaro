package com.spiedopos.catalog.domain;

import java.math.BigDecimal;
import java.util.List;

public final class ProductOptions {
  private ProductOptions() {}

  public record Input(
      String name,
      String kind,
      String exclusiveGroup,
      String ingredientId,
      String quantity,
      String groupId,
      String replacedIngredientId) {
    public Input(
        String name, String kind, String exclusiveGroup, String ingredientId, String quantity) {
      this(name, kind, exclusiveGroup, ingredientId, quantity, null, null);
    }
  }

  public record Item(
      long id,
      String name,
      String kind,
      String exclusiveGroup,
      Long ingredientId,
      String ingredientName,
      String unit,
      BigDecimal quantity,
      boolean active,
      Long groupId,
      Long replacedIngredientId,
      String replacedIngredientName) {}

  public record Group(long id, String name, int minimum, int maximum, boolean active) {}

  public record GroupInput(String name, Integer minimum, Integer maximum, String revision) {}

  public record EnabledInput(boolean enabled, String revision) {}

  public record Product(
      long id,
      String name,
      List<Item> options,
      boolean enabled,
      long revision,
      List<Group> groups) {}
}
