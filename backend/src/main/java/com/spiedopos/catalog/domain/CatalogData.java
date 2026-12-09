package com.spiedopos.catalog.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class CatalogData {
  private CatalogData() {}

  public record Category(long id, String name) {}

  public record Product(
      long id,
      String code,
      String name,
      String description,
      long categoryId,
      String categoryName,
      String imageUrl,
      boolean active,
      boolean configured,
      boolean offered,
      BigDecimal price,
      Instant revision,
      Instant priceRevision,
      Integer recipeVersion,
      String saleMode,
      Long directIngredientId,
      BigDecimal directQuantity,
      Long publishedRecipeId,
      boolean variablePrice,
      BigDecimal maximumPrice) {}

  public record SaleSetup(
      String mode,
      String ingredientId,
      String quantity,
      Instant revision,
      String publishedRecipeId) {}

  public record Page(
      List<Product> items, int page, int size, long total, boolean canManage, boolean canPrice) {}

  public record ProductInput(
      String code,
      String name,
      String description,
      String categoryId,
      Boolean active,
      Instant revision) {}

  public record DirectProduct(
      String ingredientId,
      String nature,
      String initialQuantity,
      String unitCost,
      Boolean costKnown,
      @com.fasterxml.jackson.annotation.JsonInclude(
              com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
          String stockControl) {
    public DirectProduct(
        String ingredientId,
        String nature,
        String initialQuantity,
        String unitCost,
        Boolean costKnown) {
      this(ingredientId, nature, initialQuantity, unitCost, costKnown, null);
    }

    public DirectProduct(
        String ingredientId, String nature, String initialQuantity, String unitCost) {
      this(ingredientId, nature, initialQuantity, unitCost, null, null);
    }
  }

  public record CreateProduct(
      ProductInput product, String price, String saleMode, DirectProduct direct) {
    public CreateProduct(ProductInput product, String price) {
      this(product, price, "RECETA", null);
    }
  }

  public record PriceInput(String price, Boolean offered, Instant revision) {}

  public record CategoryInput(String name) {}

  public record LineInput(String ingredientId, String quantity, String waste, String modality) {}

  public record RecipeInput(String description, String revision, List<LineInput> lines) {}

  public record PublishInput(String revision) {}

  public record Line(
      long ingredientId,
      String name,
      String unit,
      String nature,
      boolean ingredientActive,
      BigDecimal quantity,
      BigDecimal waste,
      BigDecimal gross,
      String modality,
      boolean costPending) {}

  public record Recipe(
      long id, int version, String state, long revision, String description, List<Line> lines) {}
}
