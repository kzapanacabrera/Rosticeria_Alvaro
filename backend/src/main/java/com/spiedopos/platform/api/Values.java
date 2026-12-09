package com.spiedopos.platform.api;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Validaciones de transporte exacto compartidas por los catalogos, sin Spring. */
public final class Values {
  private Values() {}

  public static long id(String value) {
    if (value == null || !value.matches("[1-9][0-9]{0,18}"))
      throw BusinessException.invalid("Selecciona una opción válida.");
    try {
      return Long.parseLong(value);
    } catch (NumberFormatException ex) {
      throw BusinessException.invalid("Selecciona una opción válida.");
    }
  }

  public static String text(String value, int max, String label) {
    if (value == null || value.isBlank() || value.strip().length() > max)
      throw BusinessException.invalid("Revisa el campo «" + label + "».");
    return value.strip();
  }

  public static String optional(String value, int max) {
    if (value == null || value.isBlank()) return null;
    if (value.length() > max) throw BusinessException.invalid("El texto es demasiado largo.");
    return value.strip();
  }

  public static BigDecimal decimal(
      String value, int precision, int scale, boolean positive, String label) {
    if (value == null || !value.matches("[0-9]{1,16}(\\.[0-9]{1,6})?"))
      throw BusinessException.invalid(
          "Revisa «" + label + "». Usa un número positivo con punto decimal.");
    try {
      var n = new BigDecimal(value).setScale(scale, RoundingMode.UNNECESSARY);
      if (n.precision() > precision || n.signum() < 0 || (positive && n.signum() == 0))
        throw new ArithmeticException();
      return n;
    } catch (ArithmeticException ex) {
      throw BusinessException.invalid("Revisa la cantidad y los decimales de «" + label + "».");
    }
  }
}
