package com.spiedopos.inventory.application.reference;

import com.spiedopos.inventory.domain.reference.IngredientData.Input;
import com.spiedopos.platform.api.*;
import java.util.Set;

public final class IngredientRules {
  private IngredientRules() {}

  public static void validate(Input input) {
    if (input == null) throw BusinessException.invalid("Completa los datos del ingrediente.");
    if (input.active() == null)
      throw BusinessException.invalid("Completa el estado del ingrediente.");
    Values.text(input.name(), 150, "Nombre");
    Values.optional(input.code(), 40);
    Values.optional(input.description(), 2000);
    Values.id(input.categoryId());
    Values.id(input.unitId());
    if (!Set.of("CRUDO", "ELABORADO", "ENVASE", "BEBIDA")
        .contains(input.nature() == null ? "" : input.nature()))
      throw BusinessException.invalid("Elige el tipo de ingrediente.");
  }
}
