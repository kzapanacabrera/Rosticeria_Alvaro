package com.spiedopos.purchasing.infrastructure.receiving;

import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.platform.api.*;
import com.spiedopos.purchasing.application.PurchaseService;
import com.spiedopos.purchasing.domain.PurchaseData.*;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/purchasing/{branchId}")
public class PurchaseController {
  private final CurrentAccess access;
  private final PurchaseService service;
  private final PurchaseAdapter store;

  public PurchaseController(CurrentAccess access, PurchaseService service, PurchaseAdapter store) {
    this.access = access;
    this.service = service;
    this.store = store;
  }

  private CurrentAccess.Scope scope(String branch, Long user, HttpSession session) {
    var s = access.selected(user, session);
    if (s.branchId() != Values.id(branch))
      throw new BusinessException(
          BusinessException.Kind.FORBIDDEN, "La sucursal cambió. Vuelve a abrir compras.");
    return s;
  }

  @GetMapping
  public Page list(
      @PathVariable String branchId,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session,
      @RequestParam(defaultValue = "0") int page) {
    return store.list(scope(branchId, user, session), page);
  }

  @PostMapping
  public Receipt receive(
      @PathVariable String branchId,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session,
      @RequestBody Input input) {
    return service.receive(scope(branchId, user, session), input);
  }

  @GetMapping("/{id:[0-9]+}")
  public Receipt get(
      @PathVariable String branchId,
      @PathVariable String id,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session) {
    return store.get(scope(branchId, user, session), Values.id(id));
  }

  @GetMapping("/operations/{key}")
  public Receipt operation(
      @PathVariable String branchId,
      @PathVariable String key,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session) {
    return store.operation(scope(branchId, user, session), key);
  }
}
