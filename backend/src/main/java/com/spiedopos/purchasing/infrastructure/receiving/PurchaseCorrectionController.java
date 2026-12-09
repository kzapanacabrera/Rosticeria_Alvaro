package com.spiedopos.purchasing.infrastructure.receiving;

import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.platform.api.*;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/purchasing/{branchId}/corrections")
public class PurchaseCorrectionController {
  private final CurrentAccess access;
  private final PurchaseCorrectionStore store;

  public PurchaseCorrectionController(CurrentAccess access, PurchaseCorrectionStore store) {
    this.access = access;
    this.store = store;
  }

  private CurrentAccess.Scope scope(Long user, HttpSession session, String branch) {
    var s = access.selected(user, session);
    if (s.branchId() != Values.id(branch))
      throw new BusinessException(BusinessException.Kind.FORBIDDEN, "Vuelve a elegir el local.");
    return s;
  }

  @GetMapping("/{id}")
  public ResponseEntity<PurchaseCorrectionStore.Detail> detail(
      @PathVariable String branchId,
      @PathVariable String id,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session) {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(store.detail(scope(user, session, branchId), Values.id(id)));
  }

  @PostMapping("/{id}")
  public OperationJournal.Result correct(
      @PathVariable String branchId,
      @PathVariable String id,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session,
      @RequestBody PurchaseCorrectionStore.Input i) {
    return store.correct(scope(user, session, branchId), Values.id(id), i);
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
