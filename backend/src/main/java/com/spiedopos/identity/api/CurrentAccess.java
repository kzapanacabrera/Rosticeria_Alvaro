package com.spiedopos.identity.api;

import jakarta.servlet.http.HttpSession;
import java.util.Set;

/** Contrato de identidad para los adaptadores HTTP de otros modulos. */
public interface CurrentAccess {
  record Scope(long userId, long branchId, Set<String> permissions) {
    public boolean has(String permission) {
      return permissions.contains(permission);
    }
  }

  Scope selected(long userId, HttpSession session);

  void require(long userId, long branchId, String permission);

  boolean canManageSharedCatalog(long userId);

  void requireSharedCatalog(long userId);
}
