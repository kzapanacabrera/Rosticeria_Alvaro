package com.spiedopos.identity.domain;

import java.time.Instant;
import java.util.UUID;

public final class AccountSecurity {
  private AccountSecurity() {}

  public static final String GENERIC =
      "Si los datos corresponden a una cuenta con correo verificado, te enviaremos un código. Revisa también la carpeta de spam.";

  public record Profile(
      String username,
      String fullName,
      String email,
      Instant verifiedAt,
      boolean mailReady,
      String suggestedEmail) {}

  public record Owner(
      long id,
      String username,
      String fullName,
      String passwordHash,
      long version,
      String email,
      Instant verifiedAt) {
    @Override
    public String toString() {
      return "Owner[id=" + id + ", credenciales ocultas]";
    }
  }

  public record PasswordChange(String currentPassword, String password) {
    @Override
    public String toString() {
      return "PasswordChange[credenciales ocultas]";
    }
  }

  public record VerifyRequest(String requestId, String email, String currentPassword) {
    @Override
    public String toString() {
      return "VerifyRequest[datos privados]";
    }
  }

  public record ConfirmCode(String requestId, String code) {
    @Override
    public String toString() {
      return "ConfirmCode[código oculto]";
    }
  }

  public record RecoveryRequest(String requestId, String username, String email) {}

  public record ResetRequest(String requestId, String code, String password) {
    @Override
    public String toString() {
      return "ResetRequest[credenciales ocultas]";
    }
  }

  public record Requested(UUID requestId, String message, int expiresInSeconds) {}

  public record Code(
      UUID id,
      long userId,
      String purpose,
      String email,
      byte[] mac,
      long version,
      byte[] encrypted,
      Instant expiresAt) {
    @Override
    public String toString() {
      return "Code[contenido oculto]";
    }
  }

  public record Delivery(UUID id, UUID lease, byte[] encrypted, String purpose) {
    @Override
    public String toString() {
      return "Delivery[contenido oculto]";
    }
  }
}
