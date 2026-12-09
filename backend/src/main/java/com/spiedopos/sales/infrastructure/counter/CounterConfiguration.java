package com.spiedopos.sales.infrastructure.counter;

import com.spiedopos.sales.application.counter.*;
import org.springframework.context.annotation.*;

@Configuration
public class CounterConfiguration {
  @Bean
  CounterCheckoutService counterCheckoutService(CounterCheckoutStore store) {
    return new CounterCheckoutService(store);
  }
}
