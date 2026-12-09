package com.spiedopos.inventory.infrastructure.stock;

import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.inventory.domain.stock.StockData.Page;
import com.spiedopos.platform.api.*;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/stock/{branchId}")
public class StockController {
  private final CurrentAccess access;
  private final StockReadStore store;
  private final StockOpeningStore openings;

  public StockController(CurrentAccess access, StockReadStore store, StockOpeningStore openings) {
    this.access = access;
    this.store = store;
    this.openings = openings;
  }

  @PostMapping("/opening")
  public com.spiedopos.inventory.domain.stock.StockData.Entry opening(
      @PathVariable String branchId,
      @AuthenticationPrincipal(expression = "id") Long userId,
      HttpSession session,
      @RequestBody com.spiedopos.inventory.domain.stock.StockData.Opening body) {
    var scope = access.selected(userId, session);
    if (scope.branchId() != Values.id(branchId))
      throw new BusinessException(
          BusinessException.Kind.FORBIDDEN, "La sucursal cambió. Vuelve a abrir esta pantalla.");
    return openings.opening(scope, body);
  }

  @GetMapping
  public Page list(
      @PathVariable String branchId,
      @AuthenticationPrincipal(expression = "id") Long userId,
      HttpSession session,
      @RequestParam(defaultValue = "") String q,
      @RequestParam(defaultValue = "false") boolean low,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "24") int size) {
    var scope = access.selected(userId, session);
    if (scope.branchId() != Values.id(branchId))
      throw new BusinessException(
          BusinessException.Kind.FORBIDDEN, "La sucursal cambió. Vuelve a abrir esta pantalla.");
    return store.list(scope, q, low, page, size);
  }
}
