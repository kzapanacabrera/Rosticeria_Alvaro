package com.spiedopos.sales.application.counter;

import com.spiedopos.platform.api.*;
import com.spiedopos.sales.domain.counter.CounterData.*;
import java.util.*;

public final class CounterRules {
  private CounterRules() {}

  private static void inventoryRevision(String value) {
    if (value != null && !value.matches("[a-f0-9]{64}"))
      throw BusinessException.invalid("Actualiza el pedido para revisar el control de inventario.");
  }

  public static UUID key(String text) {
    try {
      var id = UUID.fromString(text);
      if (!id.toString().equals(text) || id.version() != 4) throw new IllegalArgumentException();
      return id;
    } catch (Exception ex) {
      throw BusinessException.invalid("Actualiza la pantalla para identificar esta operación.");
    }
  }

  public static void modality(String value) {
    if (!Set.of("SALON", "PARA_LLEVAR").contains(value == null ? "" : value))
      throw BusinessException.invalid("Elige para llevar o en el local.");
  }

  public static void lines(List<LineInput> lines) {
    if (lines == null || lines.isEmpty() || lines.size() > 50)
      throw BusinessException.invalid("Agrega entre 1 y 50 productos al pedido.");
    var ids = new HashSet<String>();
    for (var line : lines) {
      if (line == null || line.quantity() == null || line.quantity() < 1 || line.quantity() > 99)
        throw BusinessException.invalid(
            "Revisa las cantidades del pedido (de 1 a 99 por producto).");
      Values.id(line.productId());
      if (!ids.add(lineKey(line.productId(), line.lineId())))
        throw BusinessException.invalid(
            "Una línea del pedido se repite. Actualiza sus cantidades.");
      inventoryRevision(line.inventoryRevision());
      options(line.optionIds());
    }
  }

  public static void checkout(Checkout input) {
    key(input.operationId());
    Values.id(input.branchId());
    Values.id(input.turnId());
    modality(input.modality());
    if (input.lines() == null) throw BusinessException.invalid("Agrega productos al pedido.");
    lines(
        input.lines().stream()
            .map(
                l ->
                    l == null
                        ? null
                        : new LineInput(l.productId(), l.quantity(), l.lineId(), l.optionIds()))
            .toList());
    for (var line : input.lines()) {
      Values.decimal(line.unitPrice(), 12, 2, true, "Precio");
      if (line.recipeId() != null) Values.id(line.recipeId());
      inventoryRevision(line.inventoryRevision());
    }
    if (input.payments() == null) {
      Values.id(input.paymentMethodId());
      Values.decimal(input.received(), 12, 2, false, "Dinero recibido");
      Values.optional(input.reference(), 120);
    } else {
      if (input.paymentMethodId() != null
          || input.received() != null
          || input.reference() != null
          || input.payments().isEmpty()
          || input.payments().size() > 2)
        throw BusinessException.invalid("Selecciona un pago o la combinación de efectivo y QR.");
      var methods = new HashSet<Long>();
      for (var payment : input.payments()) {
        if (payment == null || !methods.add(Values.id(payment.methodId())))
          throw BusinessException.invalid("Revisa los medios del cobro.");
        Values.decimal(payment.amount(), 12, 2, true, "Importe aplicado");
        Values.decimal(payment.received(), 12, 2, false, "Dinero recibido");
        Values.optional(payment.reference(), 120);
      }
    }
  }

  public static String lineKey(String productId, String lineId) {
    if (lineId == null) return productId;
    return key(lineId).toString();
  }

  public static List<String> options(List<String> options) {
    if (options == null) return List.of();
    if (options.size() > 20)
      throw BusinessException.invalid("Elige hasta veinte opciones por preparación.");
    var ids = new HashSet<Long>();
    for (var id : options)
      if (!ids.add(Values.id(id)))
        throw BusinessException.invalid("Una preferencia está repetida.");
    return options;
  }

  public static Object fingerprint(Checkout input) {
    var lines = new java.util.ArrayList<Object>();
    for (var l : input.lines()) {
      var value =
          new java.util.ArrayList<Object>(
              List.of(
                  lineKey(l.productId(), l.lineId()),
                  l.productId(),
                  l.quantity(),
                  new java.math.BigDecimal(l.unitPrice()).stripTrailingZeros().toPlainString(),
                  Objects.toString(l.recipeId(), ""),
                  options(l.optionIds()).stream().sorted().toList(),
                  Objects.toString(l.pricingRevision(), ""),
                  Objects.toString(l.optionRevision(), "")));
      if (l.inventoryRevision() != null) value.add(l.inventoryRevision());
      lines.add(value);
    }
    Object payment =
        input.payments() == null
            ? List.of(
                "legacy",
                input.paymentMethodId(),
                input.received(),
                Objects.toString(input.reference(), ""))
            : input.payments();
    return List.of(input.branchId(), input.turnId(), input.modality(), lines, payment);
  }
}
