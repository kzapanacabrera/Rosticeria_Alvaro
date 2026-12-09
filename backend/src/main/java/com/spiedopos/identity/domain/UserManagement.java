package com.spiedopos.identity.domain;

import java.time.Instant;
import java.util.List;

public final class UserManagement {
  private UserManagement() {}

  public record Branch(long id, String name) {}

  public record Role(long id, String code, String name) {}

  public record Options(long currentUserId, List<Branch> branches, List<Role> roles) {}

  public record Assignment(
      long branchId,
      String branchName,
      long roleId,
      String roleCode,
      String roleName,
      boolean active,
      boolean branchActive) {}

  public record User(
      long id,
      String fullName,
      String username,
      boolean active,
      long revision,
      Instant lastLogin,
      List<Assignment> assignments) {}

  public record Page(List<User> items, int page, int size, long total) {}

  public record AssignmentInput(String branchId, String roleId) {}

  public record ProfileInput(
      String fullName,
      String username,
      Boolean active,
      String revision,
      List<AssignmentInput> assignments) {}

  public record CreateInput(ProfileInput profile, String password) {
    @Override
    public String toString() {
      return "CreateInput [credenciales ocultas]";
    }
  }

  public record PasswordInput(String revision, String password, String currentPassword) {
    @Override
    public String toString() {
      return "PasswordInput [credenciales ocultas]";
    }
  }
}
