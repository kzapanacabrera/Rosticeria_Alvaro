package com.spiedopos.platform.api;

public final class BusinessException extends RuntimeException {
  public enum Kind {
    INVALID,
    MISSING,
    CONFLICT,
    FORBIDDEN
  }

  private final Kind kind;

  public BusinessException(Kind kind, String message) {
    super(message);
    this.kind = kind;
  }

  public Kind kind() {
    return kind;
  }

  public static BusinessException invalid(String message) {
    return new BusinessException(Kind.INVALID, message);
  }

  public static BusinessException missing() {
    return new BusinessException(Kind.MISSING, "No encontramos ese registro en esta sucursal.");
  }

  public static BusinessException conflict() {
    return new BusinessException(
        Kind.CONFLICT, "Otra persona cambió estos datos. Vuelve a abrirlos antes de guardar.");
  }
}
