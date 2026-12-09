package com.spiedopos.identity.infrastructure.security;

import com.spiedopos.identity.application.AccountSecurityService;
import com.spiedopos.identity.application.port.*;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
public class AccountSecurityConfiguration {
  @Bean
  AccountSecurityService accountSecurityService(
      AccountSecurityStore store,
      PasswordHasher passwords,
      RecoveryCodes codes,
      @Value("${spiedo.recovery.suggested-email:}") String email) {
    return new AccountSecurityService(store, passwords, codes, Clock.systemUTC(), email);
  }
}
