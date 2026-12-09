package com.spiedopos.sales.infrastructure.counter;

import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.platform.api.*;
import jakarta.servlet.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/sales/management/{branch}")
public class SaleManagementController {
  private final SaleManagementStore store;
  private final CurrentAccess access;

  public SaleManagementController(SaleManagementStore store, CurrentAccess access) {
    this.store = store;
    this.access = access;
  }

  private CurrentAccess.Scope scope(
      String branch, Long user, HttpSession session, HttpServletResponse response) {
    response.setHeader("Cache-Control", "no-store");
    var s = access.selected(user, session);
    if (s.branchId() != Values.id(branch))
      throw new BusinessException(
          BusinessException.Kind.FORBIDDEN, "La sucursal cambió. Vuelve a abrir la pantalla.");
    return s;
  }

  @GetMapping
  public SaleManagementStore.Page list(
      @PathVariable String branch,
      @RequestParam String from,
      @RequestParam String to,
      @RequestParam(defaultValue = "0") int page,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session,
      HttpServletResponse response) {
    return store.list(scope(branch, user, session, response), from, to, page);
  }

  @GetMapping("/{id}")
  public SaleManagementStore.Detail detail(
      @PathVariable String branch,
      @PathVariable String id,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session,
      HttpServletResponse response) {
    return store.detail(scope(branch, user, session, response), Values.id(id));
  }

  @PostMapping("/{id}")
  public OperationJournal.Result act(
      @PathVariable String branch,
      @PathVariable String id,
      @RequestBody SaleManagementStore.Input input,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session,
      HttpServletResponse response) {
    return store.act(scope(branch, user, session, response), Values.id(id), input);
  }

  @GetMapping("/operations/{key}")
  public OperationJournal.Result operation(
      @PathVariable String branch,
      @PathVariable String key,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session,
      HttpServletResponse response) {
    return store.operation(scope(branch, user, session, response), key);
  }
}
