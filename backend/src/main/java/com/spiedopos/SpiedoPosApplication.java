package com.spiedopos;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

// Los modulos anteriores quedan fuera del arranque hasta su adaptacion a V3.
@SpringBootApplication(
    scanBasePackages = {
      "com.spiedopos.identity",
      "com.spiedopos.platform",
      "com.spiedopos.catalog",
      "com.spiedopos.purchasing.infrastructure.receiving",
      "com.spiedopos.inventory.infrastructure.reference",
      "com.spiedopos.inventory.infrastructure.stock",
      "com.spiedopos.media",
      "com.spiedopos.sales.infrastructure.counter",
      "com.spiedopos.cash.infrastructure.counter",
      "com.spiedopos.payments.infrastructure.counter",
      "com.spiedopos.printing.infrastructure.browser",
      "com.spiedopos.analytics.infrastructure.counter",
      "com.spiedopos.analytics.infrastructure.dashboard",
      "com.spiedopos.expenses.infrastructure.recording"
    })
@EntityScan("com.spiedopos.identity.infrastructure.persistence")
@EnableJpaRepositories("com.spiedopos.identity.infrastructure.persistence")
public class SpiedoPosApplication {

  public static void main(String[] args) {
    SpringApplication.run(SpiedoPosApplication.class, args);
  }
}
