package com.spiedopos.sales.application.counter;

import com.spiedopos.sales.domain.counter.CounterData.*;

public interface CounterCheckoutStore {
  Receipt checkout(Checkout input);

  final class RetryTransaction extends RuntimeException {}
}
