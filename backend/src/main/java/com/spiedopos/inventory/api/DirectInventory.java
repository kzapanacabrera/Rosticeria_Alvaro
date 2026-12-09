package com.spiedopos.inventory.api;

import com.spiedopos.identity.api.CurrentAccess;

/** Crea la existencia de un producto terminado dentro de la transacción del catálogo. */
public interface DirectInventory {
  default long createUnitItem(
      CurrentAccess.Scope s,
      String name,
      String nature,
      String quantity,
      String cost,
      Boolean known) {
    return createUnitItem(s, name, nature, quantity, cost, known, "AUTOMATICO");
  }

  long createUnitItem(
      CurrentAccess.Scope scope,
      String name,
      String nature,
      String initialQuantity,
      String unitCost,
      Boolean costKnown,
      String stockControl);
}
