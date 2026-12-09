package com.spiedopos.purchasing.application;

import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.purchasing.domain.PurchaseData.*;

public interface PurchaseStore {
  Receipt receive(CurrentAccess.Scope scope, Input input);

  class Retry extends RuntimeException {}
}
