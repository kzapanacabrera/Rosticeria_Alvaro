package com.spiedopos.expenses.infrastructure.recording;

import com.spiedopos.expenses.infrastructure.recording.ExpenseStore.*;
import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.platform.api.*;
import jakarta.servlet.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/expenses/{branchId}")
public class ExpenseController {
  private final ExpenseStore store;
  private final CurrentAccess access;

  public ExpenseController(ExpenseStore store, CurrentAccess access) {
    this.store = store;
    this.access = access;
  }

  private CurrentAccess.Scope scope(
      String branch, Long user, HttpSession session, HttpServletResponse response) {
    response.setHeader("Cache-Control", "no-store");
    var s = access.selected(user, session);
    if (s.branchId() != Values.id(branch))
      throw new BusinessException(
          BusinessException.Kind.FORBIDDEN, "La sucursal cambió. Vuelve a abrir los gastos.");
    return s;
  }

  @GetMapping("/metadata")
  public Metadata metadata(
      @PathVariable String branchId,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session,
      HttpServletResponse response) {
    return store.metadata(scope(branchId, user, session, response));
  }

  @GetMapping
  public Page list(
      @PathVariable String branchId,
      @RequestParam String from,
      @RequestParam String to,
      @RequestParam(defaultValue = "0") int page,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session,
      HttpServletResponse response) {
    return store.list(scope(branchId, user, session, response), from, to, page);
  }

  @GetMapping("/operations/{key}")
  public Expense operation(
      @PathVariable String branchId,
      @PathVariable String key,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session,
      HttpServletResponse response) {
    return store.operation(scope(branchId, user, session, response), key);
  }

  @PostMapping
  public Expense create(
      @PathVariable String branchId,
      @RequestBody Input input,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session,
      HttpServletResponse response) {
    return store.create(scope(branchId, user, session, response), input);
  }

  @GetMapping("/{id}")
  public Expense get(
      @PathVariable String branchId,
      @PathVariable String id,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session,
      HttpServletResponse response) {
    return store.get(scope(branchId, user, session, response), Values.id(id));
  }

  @PostMapping("/{id}/void")
  public OperationJournal.Result reverse(
      @PathVariable String branchId,
      @PathVariable String id,
      @RequestBody VoidInput input,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session,
      HttpServletResponse response) {
    return store.voidExpense(scope(branchId, user, session, response), Values.id(id), input);
  }

  @GetMapping("/void/operations/{key}")
  public OperationJournal.Result reverseOperation(
      @PathVariable String branchId,
      @PathVariable String key,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session,
      HttpServletResponse response) {
    return store.voidOperation(scope(branchId, user, session, response), key);
  }
}
