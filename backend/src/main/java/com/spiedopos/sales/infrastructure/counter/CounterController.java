package com.spiedopos.sales.infrastructure.counter;

import com.spiedopos.cash.api.CounterCash;
import com.spiedopos.platform.api.Values;
import com.spiedopos.sales.application.counter.*;
import com.spiedopos.sales.domain.counter.CounterData.*;
import jakarta.servlet.http.HttpServletResponse;
import java.util.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/counter")
public class CounterController {
  private final CounterReadStore reads;
  private final CounterCheckoutService checkout;
  private final CounterCheckoutAdapter operations;
  private final CounterCash cash;

  public CounterController(
      CounterReadStore reads,
      CounterCheckoutService checkout,
      CounterCheckoutAdapter operations,
      CounterCash cash) {
    this.reads = reads;
    this.checkout = checkout;
    this.operations = operations;
    this.cash = cash;
  }

  @ModelAttribute
  void noCache(HttpServletResponse response) {
    response.setHeader("Cache-Control", "no-store");
  }

  @GetMapping("/branches")
  public List<Branch> branches() {
    return reads.branches();
  }

  @GetMapping("/{branchId}")
  public Context context(@PathVariable String branchId) {
    return reads.context(Values.id(branchId));
  }

  @GetMapping("/{branchId}/menu")
  public Menu menu(
      @PathVariable String branchId,
      @RequestParam(defaultValue = "") String q,
      @RequestParam(defaultValue = "") String category,
      @RequestParam(defaultValue = "PARA_LLEVAR") String modality,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "24") int size) {
    return reads.menu(Values.id(branchId), q, category, modality, page, size);
  }

  @GetMapping("/{branchId}/products/{productId}")
  public MenuProduct product(
      @PathVariable String branchId,
      @PathVariable String productId,
      @RequestParam(defaultValue = "PARA_LLEVAR") String modality) {
    var items =
        reads.menu(Values.id(branchId), "", "", modality, 0, 1, Values.id(productId)).items();
    if (items.isEmpty()) throw com.spiedopos.platform.api.BusinessException.missing();
    return items.getFirst();
  }

  @PostMapping("/{branchId}/open")
  public PublicTurn open(@PathVariable String branchId, @RequestBody OpenInput input) {
    reads.branch(Values.id(branchId));
    var turn =
        cash.open(
            Values.id(branchId),
            Values.decimal(input.opening(), 12, 2, false, "Dinero inicial"),
            CounterRules.key(input.operationId()));
    if (!turn.state().equals("ABIERTO"))
      throw new com.spiedopos.platform.api.BusinessException(
          com.spiedopos.platform.api.BusinessException.Kind.CONFLICT,
          "Esta apertura pertenece a una caja ya cerrada. Actualiza la pantalla.");
    return new PublicTurn(turn.id(), turn.openedAt());
  }

  @PostMapping("/quote")
  public Quote quote(@RequestBody QuoteInput input) {
    return reads.quote(Values.id(input.branchId()), input.modality(), input.lines(), false);
  }

  @PostMapping("/checkout")
  public Receipt checkout(@RequestBody Checkout input) {
    return checkout.checkout(input);
  }

  @GetMapping("/operations/{key}")
  public Receipt operation(@PathVariable String key) {
    return operations.find(CounterRules.key(key));
  }

  @PostMapping("/operations/{key}/print")
  public Receipt print(@PathVariable String key, @RequestBody PrintInput input) {
    return operations.requestPrint(CounterRules.key(key), CounterRules.key(input.requestId()));
  }

  @GetMapping("/{branchId}/photos/{id}")
  public ResponseEntity<byte[]> photo(@PathVariable String branchId, @PathVariable UUID id) {
    return ResponseEntity.ok()
        .contentType(MediaType.IMAGE_JPEG)
        .cacheControl(CacheControl.noStore())
        .header("X-Content-Type-Options", "nosniff")
        .body(reads.photo(Values.id(branchId), id));
  }
}
