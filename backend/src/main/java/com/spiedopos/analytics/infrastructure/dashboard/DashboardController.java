package com.spiedopos.analytics.infrastructure.dashboard;

import com.spiedopos.analytics.domain.dashboard.DashboardData.Dashboard;
import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.platform.api.*;
import com.spiedopos.platform.api.ReportPeriod;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/reports/dashboard/{branchId}")
public class DashboardController {
  private final CurrentAccess access;
  private final DashboardStore store;

  public DashboardController(CurrentAccess access, DashboardStore store) {
    this.access = access;
    this.store = store;
  }

  @GetMapping
  public Dashboard get(
      @PathVariable String branchId,
      @RequestParam String from,
      @RequestParam String to,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session,
      HttpServletResponse response) {
    response.setHeader("Cache-Control", "no-store");
    var scope = access.selected(user, session);
    if (scope.branchId() != Values.id(branchId))
      throw new BusinessException(
          BusinessException.Kind.FORBIDDEN, "La sucursal cambió. Vuelve a abrir el panel.");
    return store.read(scope, ReportPeriod.parse(from, to));
  }
}
