package com.spiedopos.cash.infrastructure.counter;

import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.platform.api.Values;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/cash/counter")
public class CounterCashController {
  private final CurrentAccess access;
  private final CounterCashAdapter cash;

  public CounterCashController(CurrentAccess access, CounterCashAdapter cash) {
    this.access = access;
    this.cash = cash;
  }

  @GetMapping
  public Object current(
      @AuthenticationPrincipal(expression = "id") Long userId, HttpSession session) {
    var scope = access.selected(userId, session);
    access.require(userId, scope.branchId(), "CERRAR_TURNO_CAJA");
    var turn = cash.current(scope.branchId());
    // No esperado, ventas, monto de apertura ni diferencias antes del cierre.
    return turn == null
        ? java.util.Map.of("open", false)
        : java.util.Map.of(
            "open", true, "id", Long.toString(turn.id()), "openedAt", turn.openedAt().toString());
  }

  @PostMapping("/{turnId}/close")
  public CounterCashAdapter.Closed close(
      @PathVariable String turnId,
      @AuthenticationPrincipal(expression = "id") Long userId,
      HttpSession session,
      @RequestBody CounterCashAdapter.Counts body) {
    return cash.close(access.selected(userId, session), Values.id(turnId), body);
  }
}
