package com.spiedopos.payments.infrastructure.counter;

import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.platform.api.*;
import jakarta.servlet.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/payments/administration/{branch}")
public class AdministrativePaymentsController {
  private final AdministrativePaymentsStore store;
  private final CurrentAccess access;

  public AdministrativePaymentsController(AdministrativePaymentsStore store, CurrentAccess access) {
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

  @GetMapping("/pending")
  public AdministrativePaymentsStore.Page pending(
      @PathVariable String branch,
      @RequestParam(defaultValue = "0") int page,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session,
      HttpServletResponse response) {
    return store.payables(scope(branch, user, session, response), page);
  }

  @GetMapping("/history")
  public AdministrativePaymentsStore.History history(
      @PathVariable String branch,
      @RequestParam String from,
      @RequestParam String to,
      @RequestParam(defaultValue = "0") int page,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session,
      HttpServletResponse response) {
    return store.history(scope(branch, user, session, response), from, to, page);
  }

  @GetMapping("/summary")
  public AdministrativePaymentsStore.Summary summary(
      @PathVariable String branch,
      @RequestParam String from,
      @RequestParam String to,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session,
      HttpServletResponse response) {
    return store.summary(scope(branch, user, session, response), from, to);
  }

  @PostMapping
  public OperationJournal.Result act(
      @PathVariable String branch,
      @RequestBody AdministrativePaymentsStore.Input input,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session,
      HttpServletResponse response) {
    return store.act(scope(branch, user, session, response), input);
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
