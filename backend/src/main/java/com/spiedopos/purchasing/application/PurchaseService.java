package com.spiedopos.purchasing.application;

import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.platform.api.*;
import com.spiedopos.purchasing.domain.PurchaseData.*;
import java.time.*;
import java.util.*;

public final class PurchaseService {
  private final PurchaseStore store;

  public PurchaseService(PurchaseStore store) {
    this.store = store;
  }

  public static UUID operation(String value) {
    try {
      UUID key = UUID.fromString(value);
      if (key.version() != 4 || !key.toString().equals(value)) throw new IllegalArgumentException();
      return key;
    } catch (Exception ex) {
      throw BusinessException.invalid("Actualiza la pantalla para identificar la compra.");
    }
  }

  public Receipt receive(CurrentAccess.Scope scope, Input input) {
    if (input == null) throw BusinessException.invalid("Completa la compra.");
    operation(input.operationId());
    Values.optional(input.document(), 100);
    Values.optional(input.notes(), 1000);
    if (input.date() == null
        || input.date().isAfter(LocalDate.now(ZoneId.of("America/La_Paz")))
        || input.date().isBefore(LocalDate.of(2000, 1, 1)))
      throw BusinessException.invalid("Revisa la fecha del comprobante; no puede ser futura.");
    if (input.lines() == null || input.lines().isEmpty() || input.lines().size() > 50)
      throw BusinessException.invalid("Agrega entre uno y cincuenta insumos.");
    var seen = new HashSet<Long>();
    for (var line : input.lines()) {
      if (line == null) throw BusinessException.invalid("Revisa los insumos.");
      Values.id(line.ingredientId());
      if (!seen.add(Values.id(line.presentationId())))
        throw BusinessException.invalid(
            "Una presentación está repetida. Corrige su cantidad en la misma línea.");
      Values.decimal(line.quantity(), 16, 6, true, "Cantidad comprada");
      if ((line.lineTotal() == null) == (line.unitPrice() == null))
        throw BusinessException.invalid(
            "Indica el precio total de la llegada o el precio unitario, nunca ambos.");
      if (line.lineTotal() != null)
        Values.decimal(line.lineTotal(), 12, 2, false, "Precio total de la llegada");
      else Values.decimal(line.unitPrice(), 16, 6, false, "Precio por presentación");
      Values.decimal(line.factor(), 16, 6, true, "Contenido por presentación");
    }
    for (int attempt = 0; attempt < 3; attempt++)
      try {
        return store.receive(scope, input);
      } catch (PurchaseStore.Retry ex) {
        /* misma operación, nueva transacción */
      }
    throw new BusinessException(
        BusinessException.Kind.CONFLICT,
        "El inventario estaba ocupado. Comprueba esta misma compra antes de volver a registrarla.");
  }
}
