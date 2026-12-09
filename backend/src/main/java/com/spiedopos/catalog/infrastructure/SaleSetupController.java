package com.spiedopos.catalog.infrastructure;

import com.spiedopos.catalog.domain.CatalogData.*;
import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.platform.api.*;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/catalog/{branchId}/products/{productId}/sale-setup")
public class SaleSetupController {
  private final CurrentAccess access;
  private final CatalogStore catalog;

  public SaleSetupController(CurrentAccess access, CatalogStore catalog) {
    this.access = access;
    this.catalog = catalog;
  }

  @PutMapping
  public Product save(
      @PathVariable String branchId,
      @PathVariable String productId,
      @RequestBody SaleSetup input,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session) {
    var scope = access.selected(user, session);
    if (scope.branchId() != Values.id(branchId))
      throw new BusinessException(BusinessException.Kind.FORBIDDEN, "Vuelve a elegir la sucursal.");
    return catalog.saleSetup(scope, Values.id(productId), input);
  }
}
