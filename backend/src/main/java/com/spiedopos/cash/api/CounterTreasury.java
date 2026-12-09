package com.spiedopos.cash.api;

import java.math.BigDecimal;
import java.util.*;

/** Orígenes y vínculo de movimientos financieros con el turno de caja. */
public interface CounterTreasury {
  static boolean valid(String mode) {
    return Set.of("CASH_BOX", "BANK_BOX", "BANK_EXTERNAL", "CASH_EXTERNAL")
        .contains(Objects.toString(mode, ""));
  }

  static boolean box(String mode) {
    return "CASH_BOX".equals(mode) || "BANK_BOX".equals(mode);
  }

  void lockDay(long branch);

  BigDecimal cashBeforeOpening(long branch);

  void attachToday(long branch, long turn);

  void record(
      long branch,
      long user,
      String origin,
      BigDecimal amount,
      UUID key,
      Long turn,
      Long payment,
      Long reversal,
      Long refund);
}
