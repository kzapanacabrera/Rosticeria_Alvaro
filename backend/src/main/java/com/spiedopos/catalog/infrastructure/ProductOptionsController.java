package com.spiedopos.catalog.infrastructure;

import com.spiedopos.catalog.domain.ProductOptions.*;
import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.platform.api.*;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/catalog/{branchId}/products/{productId}/options")
public class ProductOptionsController {
  private final ProductOptionsStore store;
  private final CurrentAccess access;

  public ProductOptionsController(ProductOptionsStore store, CurrentAccess access) {
    this.store = store;
    this.access = access;
  }

  private CurrentAccess.Scope scope(String branch, Long user, HttpSession session) {
    var s = access.selected(user, session);
    if (s.branchId() != Values.id(branch))
      throw new BusinessException(
          BusinessException.Kind.FORBIDDEN, "La sucursal cambió. Vuelve a abrir el producto.");
    return s;
  }

  @GetMapping
  public Product get(
      @PathVariable String branchId,
      @PathVariable String productId,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session) {
    return store.get(scope(branchId, user, session), Values.id(productId));
  }

  @PostMapping
  public Product create(
      @PathVariable String branchId,
      @PathVariable String productId,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session,
      @RequestBody Input input) {
    return store.save(scope(branchId, user, session), Values.id(productId), null, input);
  }

  @PutMapping("/{optionId}")
  public Product update(
      @PathVariable String branchId,
      @PathVariable String productId,
      @PathVariable String optionId,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session,
      @RequestBody Input input) {
    return store.save(
        scope(branchId, user, session), Values.id(productId), Values.id(optionId), input);
  }

  @PostMapping("/{optionId}/disable")
  public Product disable(
      @PathVariable String branchId,
      @PathVariable String productId,
      @PathVariable String optionId,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session) {
    return store.disable(scope(branchId, user, session), Values.id(productId), Values.id(optionId));
  }

  @PutMapping("/enabled")
  public Product enabled(
      @PathVariable String branchId,
      @PathVariable String productId,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session,
      @RequestBody EnabledInput input) {
    return store.enable(scope(branchId, user, session), Values.id(productId), input);
  }

  @PostMapping("/groups")
  public Product group(
      @PathVariable String branchId,
      @PathVariable String productId,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session,
      @RequestBody GroupInput input) {
    return store.group(scope(branchId, user, session), Values.id(productId), null, input);
  }

  @PutMapping("/groups/{groupId}")
  public Product groupEdit(
      @PathVariable String branchId,
      @PathVariable String productId,
      @PathVariable String groupId,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session,
      @RequestBody GroupInput input) {
    return store.group(
        scope(branchId, user, session), Values.id(productId), Values.id(groupId), input);
  }

  @PostMapping("/groups/{groupId}/disable")
  public Product groupDisable(
      @PathVariable String branchId,
      @PathVariable String productId,
      @PathVariable String groupId,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session,
      @RequestBody EnabledInput input) {
    return store.disableGroup(
        scope(branchId, user, session), Values.id(productId), Values.id(groupId), input);
  }
}
