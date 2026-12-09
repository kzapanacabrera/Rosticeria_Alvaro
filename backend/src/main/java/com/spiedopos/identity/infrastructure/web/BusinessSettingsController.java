package com.spiedopos.identity.infrastructure.web;

import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.platform.api.*;
import jakarta.servlet.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/business/{branch}")
public class BusinessSettingsController {
  private final BusinessSettingsStore store;
  private final CurrentAccess access;

  public BusinessSettingsController(BusinessSettingsStore store, CurrentAccess access) {
    this.store = store;
    this.access = access;
  }

  private CurrentAccess.Scope scope(
      String branch, Long user, HttpSession session, HttpServletResponse response) {
    response.setHeader("Cache-Control", "no-store");
    var s = access.selected(user, session);
    if (s.branchId() != Values.id(branch))
      throw new BusinessException(BusinessException.Kind.FORBIDDEN, "Vuelve a elegir el local.");
    return s;
  }

  @GetMapping
  public BusinessSettingsStore.Settings read(
      @PathVariable String branch,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session,
      HttpServletResponse response) {
    return store.read(scope(branch, user, session, response));
  }

  @PutMapping
  public BusinessSettingsStore.Settings save(
      @PathVariable String branch,
      @RequestBody BusinessSettingsStore.Settings input,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session,
      HttpServletResponse response) {
    return store.save(scope(branch, user, session, response), input);
  }
}
