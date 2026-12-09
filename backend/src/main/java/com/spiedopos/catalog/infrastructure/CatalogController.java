package com.spiedopos.catalog.infrastructure;

import com.spiedopos.catalog.domain.CatalogData.*;
import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.platform.api.*;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/catalog/{branchId}")
public class CatalogController {
  private final CurrentAccess access;
  private final CatalogStore store;

  public CatalogController(CurrentAccess access, CatalogStore store) {
    this.access = access;
    this.store = store;
  }

  private CurrentAccess.Scope scope(String branchId, Long userId, HttpSession session) {
    var scope = access.selected(userId, session);
    if (scope.branchId() != Values.id(branchId))
      throw new BusinessException(
          BusinessException.Kind.FORBIDDEN, "La sucursal cambió. Vuelve a abrir esta pantalla.");
    return scope;
  }

  @GetMapping("/products")
  public Page products(
      @PathVariable String branchId,
      @AuthenticationPrincipal(expression = "id") Long userId,
      HttpSession session,
      @RequestParam(defaultValue = "") String q,
      @RequestParam(required = false) String category,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "24") int size) {
    return store.list(scope(branchId, userId, session), q, category, page, size);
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

  @DeleteMapping("/products/{id}/recipes/{recipeId}")
  @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
  public void removeDraft(
      @PathVariable String branchId,
      @PathVariable String id,
      @PathVariable String recipeId,
      @RequestParam String revision,
      @AuthenticationPrincipal(expression = "id") Long userId,
      HttpSession session) {
    store.removeDraft(
        scope(branchId, userId, session), Values.id(id), Values.id(recipeId), revision);
  }

  @GetMapping("/products/{id}")
  public Product product(
      @PathVariable String branchId,
      @PathVariable String id,
      @AuthenticationPrincipal(expression = "id") Long userId,
      HttpSession session) {
    return store.get(scope(branchId, userId, session), Values.id(id));
  }

  @GetMapping("/products/creation")
  public CatalogStore.CreationState creation(
      @PathVariable String branchId,
      @RequestParam String code,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session) {
    return store.creation(scope(branchId, user, session), code);
  }

  @DeleteMapping("/products/{id}")
  @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
  public void archive(
      @PathVariable String branchId,
      @PathVariable String id,
      @RequestParam Instant revision,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session) {
    store.archive(scope(branchId, user, session), Values.id(id), revision);
  }

  @GetMapping("/categories")
  public List<Category> categories(
      @PathVariable String branchId,
      @AuthenticationPrincipal(expression = "id") Long userId,
      HttpSession session) {
    return store.categories(scope(branchId, userId, session));
  }

  @PostMapping("/categories")
  public Category category(
      @PathVariable String branchId,
      @AuthenticationPrincipal(expression = "id") Long userId,
      HttpSession session,
      @RequestBody CategoryInput body) {
    return store.category(scope(branchId, userId, session), body);
  }

  @PostMapping("/products")
  public Product create(
      @PathVariable String branchId,
      @AuthenticationPrincipal(expression = "id") Long userId,
      HttpSession session,
      @RequestBody CreateProduct body) {
    return store.create(scope(branchId, userId, session), body);
  }

  @PutMapping("/products/{id}")
  public Product update(
      @PathVariable String branchId,
      @PathVariable String id,
      @AuthenticationPrincipal(expression = "id") Long userId,
      HttpSession session,
      @RequestBody ProductInput body) {
    return store.update(scope(branchId, userId, session), Values.id(id), body);
  }

  @PutMapping("/products/{id}/price")
  public Product price(
      @PathVariable String branchId,
      @PathVariable String id,
      @AuthenticationPrincipal(expression = "id") Long userId,
      HttpSession session,
      @RequestBody PriceInput body) {
    return store.price(scope(branchId, userId, session), Values.id(id), body);
  }

  @PostMapping(value = "/products/{id}/photo", consumes = "multipart/form-data")
  public Product upload(
      @PathVariable String branchId,
      @PathVariable String id,
      @AuthenticationPrincipal(expression = "id") Long userId,
      HttpSession session,
      @RequestParam MultipartFile file,
      @RequestParam Instant revision)
      throws IOException {
    return store.photo(scope(branchId, userId, session), Values.id(id), file.getBytes(), revision);
  }

  @DeleteMapping("/products/{id}/photo")
  public Product removePhoto(
      @PathVariable String branchId,
      @PathVariable String id,
      @AuthenticationPrincipal(expression = "id") Long userId,
      HttpSession session,
      @RequestParam Instant revision) {
    return store.photo(scope(branchId, userId, session), Values.id(id), null, revision);
  }

  @GetMapping("/products/{id}/recipes")
  public List<Recipe> recipes(
      @PathVariable String branchId,
      @PathVariable String id,
      @AuthenticationPrincipal(expression = "id") Long userId,
      HttpSession session,
      @RequestParam(defaultValue = "2147483647") int beforeVersion) {
    return store.recipes(scope(branchId, userId, session), Values.id(id), beforeVersion);
  }

  @PostMapping("/products/{id}/recipes")
  public Recipe draft(
      @PathVariable String branchId,
      @PathVariable String id,
      @AuthenticationPrincipal(expression = "id") Long userId,
      HttpSession session) {
    return store.draft(scope(branchId, userId, session), Values.id(id));
  }

  @PutMapping("/products/{id}/recipes/{recipeId}")
  public Recipe save(
      @PathVariable String branchId,
      @PathVariable String id,
      @PathVariable String recipeId,
      @AuthenticationPrincipal(expression = "id") Long userId,
      HttpSession session,
      @RequestBody RecipeInput body) {
    return store.save(scope(branchId, userId, session), Values.id(id), Values.id(recipeId), body);
  }

  @PostMapping("/products/{id}/recipes/{recipeId}/publish")
  public Recipe publish(
      @PathVariable String branchId,
      @PathVariable String id,
      @PathVariable String recipeId,
      @AuthenticationPrincipal(expression = "id") Long userId,
      HttpSession session,
      @RequestBody PublishInput body) {
    return store.publish(
        scope(branchId, userId, session), Values.id(id), Values.id(recipeId), body);
  }

  @PostMapping("/products/{id}/recipes/{recipeId}/copy")
  public Recipe copyRecipe(
      @PathVariable String branchId,
      @PathVariable String id,
      @PathVariable String recipeId,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session) {
    return store.copyRecipe(scope(branchId, user, session), Values.id(id), Values.id(recipeId));
  }

  @DeleteMapping("/products/{id}/recipes/{recipeId}/archive")
  @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
  public void archiveRecipe(
      @PathVariable String branchId,
      @PathVariable String id,
      @PathVariable String recipeId,
      @RequestParam String revision,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session) {
    store.archiveRecipe(
        scope(branchId, user, session), Values.id(id), Values.id(recipeId), revision);
  }
}
