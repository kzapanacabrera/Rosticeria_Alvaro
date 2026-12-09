package com.spiedopos.sales.application.counter;

import com.spiedopos.platform.api.*;
import com.spiedopos.sales.domain.counter.CounterData.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class PaymentSplit {
  private PaymentSplit() {}

  public record Part(
      Method method, BigDecimal applied, BigDecimal received, String reference, UUID key) {}

  public static List<Part> resolve(Checkout input, BigDecimal total, List<Method> methods) {
    var requested =
        input.payments() == null
            ? List.of(
                new Allocation(
                    input.paymentMethodId(),
                    total.toPlainString(),
                    input.received(),
                    input.reference()))
            : input.payments();
    var result = new ArrayList<Part>();
    BigDecimal applied = BigDecimal.ZERO;
    for (int n = 0; n < requested.size(); n++) {
      var item = requested.get(n);
      var method =
          methods.stream()
              .filter(m -> m.id() == Values.id(item.methodId()))
              .findFirst()
              .orElseThrow(() -> BusinessException.invalid("Elige un medio de pago disponible."));
      var amount = Values.decimal(item.amount(), 12, 2, true, "Importe aplicado");
      var received = Values.decimal(item.received(), 12, 2, false, "Dinero recibido");
      var reference = Values.optional(item.reference(), 120);
      if (received.compareTo(amount) < 0)
        throw BusinessException.invalid("El dinero recibido no alcanza para la parte en efectivo.");
      if (!method.group().equals("EFECTIVO")
          && (received.compareTo(amount) != 0 || reference == null))
        throw BusinessException.invalid(
            "Confirma el importe exacto y la referencia del pago digital.");
      UUID key =
          input.payments() == null
              ? CounterRules.key(input.operationId())
              : UUID.nameUUIDFromBytes(
                  (input.operationId() + ":payment:" + n).getBytes(StandardCharsets.UTF_8));
      result.add(
          new Part(
              method, amount, received, method.group().equals("EFECTIVO") ? null : reference, key));
      applied = applied.add(amount);
    }
    if (applied.compareTo(total) != 0)
      throw BusinessException.invalid(
          "La suma de efectivo y QR debe coincidir exactamente con el total del pedido.");
    if (result.size() == 2
        && !result.stream()
            .map(p -> p.method().group())
            .collect(java.util.stream.Collectors.toSet())
            .equals(Set.of("EFECTIVO", "QR")))
      throw BusinessException.invalid(
          "El cobro combinado permite una parte en efectivo y otra por QR.");
    return List.copyOf(result);
  }
}
