package com.spiedopos.payments.infrastructure.counter;

import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.platform.api.*;
import jakarta.servlet.http.HttpSession;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/payments/administration/{branchId}/corrections")
public class PaymentCorrectionController {
  private final CurrentAccess access;
  private final PaymentCorrectionStore store;

  public PaymentCorrectionController(CurrentAccess access, PaymentCorrectionStore store) {
    this.access = access;
    this.store = store;
  }

  private CurrentAccess.Scope scope(Long user, HttpSession session, String branch) {
    var s = access.selected(user, session);
    if (s.branchId() != Values.id(branch))
      throw new BusinessException(BusinessException.Kind.FORBIDDEN, "Vuelve a elegir el local.");
    return s;
  }

  @GetMapping("/payments")
  public List<PaymentCorrectionStore.Payment> payments(
      @PathVariable String branchId,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session,
      @RequestParam String from,
      @RequestParam String to,
      @RequestParam(defaultValue = "0") int page) {
    return store.payments(scope(user, session, branchId), from, to, page);
  }

  @GetMapping("/credits")
  public List<PaymentCorrectionStore.Credit> credits(
      @PathVariable String branchId,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session) {
    return store.credits(scope(user, session, branchId));
  }

  @GetMapping("/history")
  public List<PaymentCorrectionStore.Recovery> history(
      @PathVariable String branchId,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session,
      @RequestParam String from,
      @RequestParam String to,
      @RequestParam(defaultValue = "0") int page) {
    return store.recoveries(scope(user, session, branchId), from, to, page);
  }

  @PostMapping
  public OperationJournal.Result act(
      @PathVariable String branchId,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session,
      @RequestBody PaymentCorrectionStore.Input i) {
    return store.act(scope(user, session, branchId), i);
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
