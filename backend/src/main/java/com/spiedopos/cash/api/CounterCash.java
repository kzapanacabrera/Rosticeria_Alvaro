package com.spiedopos.cash.api;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public interface CounterCash {
  record Turn(long id, long branchId, long actorId, Instant openedAt, String state) {}

  Turn current(long branchId);

  Turn open(long branchId, BigDecimal opening, UUID key);

  /** Bloquea el turno durante la transacción de venta y verifica su identidad exacta. */
  Turn lockOpen(long branchId, long turnId);
}
