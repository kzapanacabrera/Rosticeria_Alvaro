package com.spiedopos.sales.application.counter;

import com.spiedopos.platform.api.BusinessException;
import com.spiedopos.sales.domain.counter.CounterData.*;

public final class CounterCheckoutService {
  private final CounterCheckoutStore store;

  public CounterCheckoutService(CounterCheckoutStore store) {
    this.store = store;
  }

  public Receipt checkout(Checkout input) {
    CounterRules.checkout(input);
    for (int attempt = 0; attempt < 3; attempt++) {
      try {
        return store.checkout(input);
      } catch (CounterCheckoutStore.RetryTransaction retry) {
        /* misma clave; nueva transacción del adaptador */
      }
    }
    throw new BusinessException(
        BusinessException.Kind.CONFLICT,
        "La caja estaba ocupada. Comprueba esta misma operación antes de volver a cobrar.");
  }
}
