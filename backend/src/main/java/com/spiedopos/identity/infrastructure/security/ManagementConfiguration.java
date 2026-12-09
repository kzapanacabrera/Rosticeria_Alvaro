package com.spiedopos.identity.infrastructure.security;

import com.spiedopos.identity.application.UserManagementService;
import com.spiedopos.identity.application.port.*;
import org.springframework.context.annotation.*;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration
public class ManagementConfiguration {
  @Bean
  PasswordHasher passwordHasher(PasswordEncoder encoder) {
    return new PasswordHasher() {
      public String encode(String password) {
        return encoder.encode(password);
      }

      public boolean matches(String password, String hash) {
        return encoder.matches(password, hash);
      }
    };
  }

  @Bean
  UserManagementService userManagementService(
      UserManagementStore store, PasswordHasher passwords, IdentityStore accounts) {
    return new UserManagementService(store, passwords, accounts);
  }
}
