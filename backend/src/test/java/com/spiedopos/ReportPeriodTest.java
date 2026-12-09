package com.spiedopos;

import static org.assertj.core.api.Assertions.*;

import com.spiedopos.platform.api.*;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class ReportPeriodTest {
  @Test
  void localDayIncludesItsEntireBolivianDayWithoutServerTimezoneDependence() {
    var p = ReportPeriod.parse("2026-11-01", "2026-11-01");
    assertThat(p.start()).isEqualTo(Instant.parse("2026-11-01T04:00:00Z"));
    assertThat(p.end()).isEqualTo(Instant.parse("2026-11-02T04:00:00Z"));
    assertThat(p.previous().from()).hasToString("2026-10-31");
  }

  @Test
  void boundsAndLeapYearAreValidated() {
    assertThat(ReportPeriod.parse("2024-01-01", "2024-12-31").days()).isEqualTo(366);
    for (String[] pair :
        new String[][] {
          {"2026-02-30", "2026-03-01"},
          {"2026-01-01", "2027-01-02"},
          {"2026-11-03", "2026-11-01"},
          {"1999-12-31", "1999-12-31"},
          {"2026-1-1", "2026-01-01"}
        })
      assertThatThrownBy(() -> ReportPeriod.parse(pair[0], pair[1]))
          .isInstanceOf(BusinessException.class);
  }
}
