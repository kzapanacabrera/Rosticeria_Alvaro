package com.spiedopos.cash.infrastructure.counter;

import com.spiedopos.cash.api.CounterTreasury;
import com.spiedopos.platform.api.*;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class CounterTreasuryAdapter implements CounterTreasury {
  private final JdbcTemplate j;

  public CounterTreasuryAdapter(JdbcTemplate j) {
    this.j = j;
  }

  public void lockDay(long branch) {
    j.queryForObject(
        "SELECT pg_advisory_xact_lock(hashtextextended('mostrador-caja-'||?::text,103))",
        Object.class,
        branch);
  }

  public BigDecimal cashBeforeOpening(long branch) {
    return j.queryForObject(
        "SELECT coalesce(sum(CASE WHEN sentido='SALIDA' THEN monto ELSE -monto END),0) FROM tesoreria_movimientos WHERE sucursal_id=? AND turno_caja_id IS NULL AND origen='CASH_BOX' AND fecha_operativa=(CURRENT_TIMESTAMP AT TIME ZONE 'America/La_Paz')::date",
        BigDecimal.class,
        branch);
  }

  public void attachToday(long branch, long turn) {
    j.update(
        "UPDATE tesoreria_movimientos SET turno_caja_id=? WHERE sucursal_id=? AND turno_caja_id IS NULL AND origen IN ('CASH_BOX','BANK_BOX') AND fecha_operativa=(CURRENT_TIMESTAMP AT TIME ZONE 'America/La_Paz')::date",
        turn,
        branch);
  }

  public void record(
      long branch,
      long user,
      String origin,
      BigDecimal amount,
      UUID key,
      Long turn,
      Long payment,
      Long reversal,
      Long refund) {
    j.update(
        "INSERT INTO tesoreria_movimientos(sucursal_id,usuario_id,clave,pago_id,reversion_id,reintegro_id,origen,sentido,monto,turno_caja_id) VALUES(?,?,?,?,?,?,?,?,?,?)",
        branch,
        user,
        key,
        payment,
        reversal,
        refund,
        origin,
        payment != null ? "SALIDA" : "ENTRADA",
        amount,
        turn);
  }
}
