package com.spiedopos.identity.domain;

import java.util.Set;

public record BranchAccess(
    long id, String name, String roleCode, String roleName, Set<String> permissions) {
  public BranchAccess {
    permissions = Set.copyOf(permissions);
  }
}
