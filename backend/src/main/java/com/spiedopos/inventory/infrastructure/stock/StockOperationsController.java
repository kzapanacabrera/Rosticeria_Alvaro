package com.spiedopos.inventory.infrastructure.stock;

import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.platform.api.*;
import jakarta.servlet.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/stock/{branch}/actions")
public class StockOperationsController {
  @GetMapping("/ingredients")
  public java.util.List<StockOperationsStore.Ingredient> ingredients(
      @PathVariable String branch,
      @RequestParam(defaultValue = "") String q,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "100") int size,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session,
      HttpServletResponse response) {
    return store.ingredients(scope(branch, user, session, response), q, page, size);
  }

  private final StockOperationsStore store;
  private final CurrentAccess access;

  public StockOperationsController(StockOperationsStore store, CurrentAccess access) {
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

  @GetMapping("/metadata")
  public StockOperationsStore.Metadata metadata(
      @PathVariable String branch,
      @RequestParam String ingredient,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session,
      HttpServletResponse response) {
    return store.metadata(scope(branch, user, session, response), Values.id(ingredient));
  }

  @PostMapping
  public OperationJournal.Result act(
      @PathVariable String branch,
      @RequestBody StockOperationsStore.Input input,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session,
      HttpServletResponse response) {
    return store.act(scope(branch, user, session, response), input);
  }

  @GetMapping("/{key}")
  public OperationJournal.Result operation(
      @PathVariable String branch,
      @PathVariable String key,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session,
      HttpServletResponse response) {
    return store.operation(scope(branch, user, session, response), key);
  }
}
