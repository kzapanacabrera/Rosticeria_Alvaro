package com.spiedopos.payments.infrastructure.counter;

import com.spiedopos.payments.api.CounterPayments;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CounterPaymentAdapter implements CounterPayments {
  private final JdbcTemplate jdbc;

  public CounterPaymentAdapter(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Transactional
  public void collect(
      long orderId,
      long branchId,
      long turnId,
      long actorId,
      long methodId,
      BigDecimal paid,
      BigDecimal received,
      String reference,
      UUID operation) {
    jdbc.update(
        "INSERT INTO orden_pagos(orden_id,sucursal_id,turno_caja_id,forma_pago_id,usuario_id,clave_idempotencia,tipo_agrupacion,monto_pagado,monto_recibido,referencia_transaccion) VALUES(?,?,?,?,?,?,'EFECTIVO',?,?,?)",
        orderId,
        branchId,
        turnId,
        methodId,
        actorId,
        operation,
        paid,
        received,
        reference);
  }
}
