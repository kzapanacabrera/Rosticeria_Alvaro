package com.spiedopos.identity.application;

import com.spiedopos.identity.application.port.IdentityStore;
import com.spiedopos.identity.domain.Account;
import com.spiedopos.identity.domain.BranchAccess;
import java.util.List;

public class IdentityService {
  private final IdentityStore store;

  public IdentityService(IdentityStore store) {
    this.store = store;
  }

  public Account activeAccount(long id) {
    return store
        .findById(id)
        .filter(Account::active)
        .orElseThrow(
            () ->
                new AccessDenied(
                    "Tu acceso ya no está habilitado. Habla con la persona responsable."));
  }

  public List<BranchAccess> branches(long id) {
    activeAccount(id);
    return store.branches(id);
  }

  public BranchAccess requireBranch(long userId, long branchId) {
    return branches(userId).stream()
        .filter(b -> b.id() == branchId)
        .findFirst()
        .orElseThrow(() -> new AccessDenied("No tienes acceso a esa sucursal."));
  }
}
