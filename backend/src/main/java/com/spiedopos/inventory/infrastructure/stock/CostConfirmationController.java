package com.spiedopos.inventory.infrastructure.stock;

import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.platform.api.*;
import jakarta.servlet.http.HttpSession;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/stock/{branchId}/costs")
public class CostConfirmationController {
  private final CurrentAccess access;
  private final CostConfirmationStore store;

  public CostConfirmationController(CurrentAccess access, CostConfirmationStore store) {
    this.access = access;
    this.store = store;
  }

  private CurrentAccess.Scope scope(Long user, HttpSession session, String branch) {
    var s = access.selected(user, session);
    if (s.branchId() != Values.id(branch))
      throw new BusinessException(BusinessException.Kind.FORBIDDEN, "Vuelve a elegir el local.");
    return s;
  }

  @GetMapping
  public List<CostConfirmationStore.Pending> pending(
      @PathVariable String branchId,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session,
      @RequestParam String from,
      @RequestParam String to) {
    return store.pending(scope(user, session, branchId), from, to);
  }

  @PostMapping
  public OperationJournal.Result confirm(
      @PathVariable String branchId,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session,
      @RequestBody CostConfirmationStore.Input i) {
    return store.confirm(scope(user, session, branchId), i);
  }

  @GetMapping("/operations/{key}")
  public OperationJournal.Result operation(
      @PathVariable String branchId,
      @PathVariable String key,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session) {
    return store.operation(scope(user, session, branchId), key);
  }
}
