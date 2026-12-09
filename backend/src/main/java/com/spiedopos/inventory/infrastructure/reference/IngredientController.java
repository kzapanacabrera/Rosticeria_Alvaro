package com.spiedopos.inventory.infrastructure.reference;

import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.inventory.domain.reference.IngredientData.*;
import com.spiedopos.platform.api.*;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.time.Instant;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/ingredients/{branchId}")
public class IngredientController {
  private final CurrentAccess access;
  private final IngredientStore store;

  public IngredientController(CurrentAccess access, IngredientStore store) {
    this.access = access;
    this.store = store;
  }

  private CurrentAccess.Scope scope(String branchId, Long userId, HttpSession session) {
    var s = access.selected(userId, session);
    if (s.branchId() != Values.id(branchId))
      throw new BusinessException(
          BusinessException.Kind.FORBIDDEN, "La sucursal cambió. Vuelve a abrir esta pantalla.");
    return s;
  }

  @GetMapping
  public Page list(
      @PathVariable String branchId,
      @AuthenticationPrincipal(expression = "id") Long userId,
      HttpSession session,
      @RequestParam(defaultValue = "") String q,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "50") int size,
      @RequestParam(defaultValue = "false") boolean includeInactive) {
    return store.list(scope(branchId, userId, session), q, page, size, includeInactive);
  }

  @GetMapping("/{id}")
  public Ingredient get(
      @PathVariable String branchId,
      @PathVariable String id,
      @AuthenticationPrincipal(expression = "id") Long userId,
      HttpSession session) {
    return store.get(scope(branchId, userId, session), Values.id(id));
  }

  @GetMapping("/options")
  public Options options(
      @PathVariable String branchId,
      @AuthenticationPrincipal(expression = "id") Long userId,
      HttpSession session) {
    return store.options(scope(branchId, userId, session));
  }

  @PostMapping("/categories")
  public Choice category(
      @PathVariable String branchId,
      @AuthenticationPrincipal(expression = "id") Long userId,
      HttpSession session,
      @RequestBody CategoryInput body) {
    return store.category(scope(branchId, userId, session), body);
  }

  @PostMapping
  public Ingredient create(
      @PathVariable String branchId,
      @AuthenticationPrincipal(expression = "id") Long userId,
      HttpSession session,
      @RequestBody Input body) {
    return store.create(scope(branchId, userId, session), body);
  }

  @DeleteMapping("/{id}")
  @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
  public void remove(
      @PathVariable String branchId,
      @PathVariable String id,
      @RequestParam Instant revision,
      @AuthenticationPrincipal(expression = "id") Long userId,
      HttpSession session) {
    store.remove(scope(branchId, userId, session), Values.id(id), revision);
  }

  @DeleteMapping("/categories/{id}")
  @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
  public void removeCategory(
      @PathVariable String branchId,
      @PathVariable String id,
      @AuthenticationPrincipal(expression = "id") Long userId,
      HttpSession session) {
    store.removeCategory(scope(branchId, userId, session), Values.id(id));
  }

  @PutMapping("/{id}")
  public Ingredient update(
      @PathVariable String branchId,
      @PathVariable String id,
      @AuthenticationPrincipal(expression = "id") Long userId,
      HttpSession session,
      @RequestBody Input body) {
    return store.update(scope(branchId, userId, session), Values.id(id), body);
  }

  @PostMapping(value = "/{id}/photo", consumes = "multipart/form-data")
  public Ingredient upload(
      @PathVariable String branchId,
      @PathVariable String id,
      @AuthenticationPrincipal(expression = "id") Long userId,
      HttpSession session,
      @RequestParam MultipartFile file,
      @RequestParam Instant revision)
      throws IOException {
    return store.photo(scope(branchId, userId, session), Values.id(id), file.getBytes(), revision);
  }

  @DeleteMapping("/{id}/photo")
  public Ingredient remove(
      @PathVariable String branchId,
      @PathVariable String id,
      @AuthenticationPrincipal(expression = "id") Long userId,
      HttpSession session,
      @RequestParam Instant revision) {
    return store.photo(scope(branchId, userId, session), Values.id(id), null, revision);
  }
}
