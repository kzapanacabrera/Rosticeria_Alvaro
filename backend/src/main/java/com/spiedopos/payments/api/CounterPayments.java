package com.spiedopos.payments.api;

import java.math.BigDecimal;
import java.util.UUID;

public interface CounterPayments {
  void collect(
      long orderId,
      long branchId,
      long turnId,
      long actorId,
      long methodId,
      BigDecimal paid,
      BigDecimal received,
      String reference,
      UUID operation);
}
