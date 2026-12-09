package com.spiedopos.inventory.infrastructure.stock;

import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.inventory.api.DirectInventory;
import com.spiedopos.inventory.domain.reference.IngredientData;
import com.spiedopos.inventory.domain.stock.StockData;
import com.spiedopos.inventory.infrastructure.reference.IngredientStore;
import com.spiedopos.platform.api.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.*;

@Component
public class DirectInventoryAdapter implements DirectInventory {
  private final JdbcTemplate j;
  private final IngredientStore ingredients;
  private final StockOpeningStore stock;

  public DirectInventoryAdapter(
      JdbcTemplate j, IngredientStore ingredients, StockOpeningStore stock) {
    this.j = j;
    this.ingredients = ingredients;
    this.stock = stock;
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public long createUnitItem(
      CurrentAccess.Scope s,
      String name,
      String nature,
      String quantity,
      String cost,
      Boolean costKnown,
      String stockControl) {
    if (!Set.of("BEBIDA", "ELABORADO").contains(Objects.toString(nature, "")))
      throw BusinessException.invalid("Elige el tipo del producto en inventario.");
    long category =
        j.queryForObject(
            "INSERT INTO categorias_insumo(nombre) VALUES('Productos por unidad') ON CONFLICT(nombre) DO UPDATE SET nombre=excluded.nombre RETURNING id",
            Long.class);
    long unit =
        j.queryForObject("SELECT id FROM unidades_medida WHERE codigo='UNIDAD'", Long.class);
    var ingredient =
        ingredients.create(
            s,
            new IngredientData.Input(
                null,
                name,
                null,
                Long.toString(category),
                Long.toString(unit),
                nature,
                true,
                null,
                stockControl));
    if (!"SIN_CONTROL".equals(stockControl) && quantity != null && !quantity.isBlank()) {
      var qty = Values.decimal(quantity, 16, 6, false, "Unidades disponibles");
      if (qty.stripTrailingZeros().scale() > 0)
        throw BusinessException.invalid("Indica unidades completas, por ejemplo 12 botellas.");
      if (qty.signum() > 0)
        stock.opening(
            s,
            new StockData.Opening(
                UUID.randomUUID().toString(),
                Long.toString(ingredient.id()),
                quantity,
                cost,
                "Existencias iniciales al crear " + name,
                costKnown));
    }
    return ingredient.id();
  }
}
