package com.spiedopos.catalog.application;

import com.spiedopos.catalog.domain.CatalogData.*;
import com.spiedopos.platform.api.*;
import java.util.*;

/** Reglas del catalogo sin persistencia ni dependencias web. */
public final class CatalogRules {
  private CatalogRules() {}

  public static void product(ProductInput input) {
    if (input == null) throw BusinessException.invalid("Completa los datos del producto.");
    if (input.active() == null)
      throw BusinessException.invalid("Indica si el producto estará activo.");
    Values.text(input.name(), 150, "Nombre");
    Values.id(input.categoryId());
    Values.optional(input.code(), 40);
    Values.optional(input.description(), 2000);
  }

  public static void recipe(RecipeInput input) {
    if (input == null || input.lines() == null || input.lines().size() > 80)
      throw BusinessException.invalid("La receta admite hasta 80 ingredientes.");
    Values.optional(input.description(), 2000);
    var keys = new HashSet<String>();
    for (var line : input.lines()) {
      if (line == null) throw BusinessException.invalid("Revisa los ingredientes de la receta.");
      long id = Values.id(line.ingredientId());
      Values.decimal(line.quantity(), 16, 6, true, "Cantidad");
      var waste = Values.decimal(line.waste(), 5, 2, false, "Pérdida al preparar");
      if (waste.intValue() >= 100)
        throw BusinessException.invalid("La pérdida debe ser menor que 100%.");
      if (!Set.of("TODAS", "SALON", "PARA_LLEVAR")
          .contains(line.modality() == null ? "" : line.modality()))
        throw BusinessException.invalid("Elige cuándo se usa el ingrediente.");
      if (!keys.add(id + ":" + line.modality()))
        throw BusinessException.invalid("Ese ingrediente está repetido para la misma modalidad.");
    }
  }

  public static long revision(String value) {
    if (value == null || !value.matches("[0-9]{1,18}")) throw BusinessException.conflict();
    return Long.parseLong(value);
  }
}
