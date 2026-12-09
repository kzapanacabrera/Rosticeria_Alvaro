package com.spiedopos.purchasing.infrastructure.receiving;

import com.spiedopos.purchasing.application.*;
import org.springframework.context.annotation.*;

@Configuration
public class PurchaseConfiguration {
  @Bean
  PurchaseService purchaseService(PurchaseStore store) {
    return new PurchaseService(store);
  }
}
