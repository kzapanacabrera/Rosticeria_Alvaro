package com.spiedopos.platform.api;

import java.time.*;
import java.time.temporal.ChronoUnit;

/** Días civiles del negocio; el extremo final de las consultas es exclusivo. */
public record ReportPeriod(LocalDate from, LocalDate to) {
  public static final ZoneId ZONE = ZoneId.of("America/La_Paz");

  public static ReportPeriod parse(String from, String to) {
    try {
      if (from == null
          || to == null
          || !from.matches("\\d{4}-\\d{2}-\\d{2}")
          || !to.matches("\\d{4}-\\d{2}-\\d{2}")) throw new IllegalArgumentException();
      var result = new ReportPeriod(LocalDate.parse(from), LocalDate.parse(to));
      if (result.from().getYear() < 2000
          || result.to().getYear() > 9998
          || result.days() < 1
          || result.days() > 366) throw new IllegalArgumentException();
      return result;
    } catch (RuntimeException ex) {
      throw BusinessException.invalid("Elige fechas válidas, en orden, con un máximo de 366 días.");
    }
  }

  public long days() {
    return ChronoUnit.DAYS.between(from, to) + 1;
  }

  public Instant start() {
    return from.atStartOfDay(ZONE).toInstant();
  }

  public Instant end() {
    return to.plusDays(1).atStartOfDay(ZONE).toInstant();
  }

  public ReportPeriod previous() {
    return new ReportPeriod(from.minusDays(days()), from.minusDays(1));
  }
}
