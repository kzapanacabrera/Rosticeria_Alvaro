package com.spiedopos.identity.application;

import com.spiedopos.identity.application.port.*;
import com.spiedopos.identity.domain.UserManagement.*;
import com.spiedopos.platform.api.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class UserManagementService {
  private final UserManagementStore store;
  private final PasswordHasher passwords;
  private final IdentityStore accounts;

  public UserManagementService(
      UserManagementStore store, PasswordHasher passwords, IdentityStore accounts) {
    this.store = store;
    this.passwords = passwords;
    this.accounts = accounts;
  }

  public boolean canManage(long actorId, long branchId) {
    return store.canManage(actorId, branchId);
  }

  public Options options(long actorId, long branchId) {
    store.requireManage(actorId, branchId);
    return store.options(actorId, branchId);
  }

  public Page list(long actorId, long branchId, String query, int page, int size) {
    return list(actorId, branchId, query, page, size, true);
  }

  public Page list(
      long actorId, long branchId, String query, int page, int size, boolean includeInactive) {
    store.requireManage(actorId, branchId);
    if (page < 0 || page > 100000 || size < 1 || size > 50)
      throw BusinessException.invalid("Revisa la página solicitada.");
    return store.list(actorId, branchId, Values.optional(query, 100), page, size, includeInactive);
  }

  public User remove(long actorId, long branchId, long userId, String revision) {
    store.requireManage(actorId, branchId);
    if (actorId == userId)
      throw BusinessException.invalid(
          "No puedes eliminar tu propia cuenta mientras la estás usando.");
    return store.remove(actorId, branchId, userId, revision(revision));
  }

  public User get(long actorId, long branchId, long userId) {
    store.requireManage(actorId, branchId);
    return store.get(actorId, branchId, userId);
  }

  public User create(long actorId, long branchId, CreateInput input) {
    store.requireManage(actorId, branchId);
    if (input == null) throw BusinessException.invalid("Completa los datos de la persona.");
    var profile = profile(input.profile());
    validatePassword(input.password());
    return store.create(actorId, branchId, profile, passwords.encode(input.password()));
  }

  public User update(long actorId, long branchId, long userId, ProfileInput input) {
    store.requireManage(actorId, branchId);
    var profile = profile(input);
    return store.update(actorId, branchId, userId, revision(input.revision()), profile);
  }

  public User resetPassword(long actorId, long branchId, long userId, PasswordInput input) {
    store.requireManage(actorId, branchId);
    validatePassword(input.password());
    long revision = revision(input.revision());
    if (actorId == userId) {
      var account = accounts.findById(actorId).orElseThrow(BusinessException::missing);
      if (input.currentPassword() == null
          || input.currentPassword().getBytes(StandardCharsets.UTF_8).length > 72
          || !passwords.matches(input.currentPassword(), account.passwordHash()))
        throw BusinessException.invalid("Tu contraseña actual no coincide.");
    }
    return store.resetPassword(
        actorId, branchId, userId, revision, passwords.encode(input.password()));
  }

  private ProfileInput profile(ProfileInput input) {
    if (input == null
        || input.active() == null
        || input.assignments() == null
        || input.assignments().size() > 100)
      throw BusinessException.invalid("Completa el estado y las sucursales de la persona.");
    String name = Values.text(input.fullName(), 150, "Nombre completo"),
        username = Values.text(input.username(), 50, "Usuario").toLowerCase(Locale.ROOT);
    if (!username.matches("[a-z0-9][a-z0-9._-]{2,49}"))
      throw BusinessException.invalid(
          "El usuario debe tener de 3 a 50 letras sin tildes, números, puntos o guiones.");
    if (input.active() && input.assignments().isEmpty())
      throw BusinessException.invalid(
          "Elige al menos una sucursal y un trabajo para este acceso activo.");
    var branches = new HashSet<Long>();
    for (var assignment : input.assignments()) {
      if (assignment == null || !branches.add(Values.id(assignment.branchId())))
        throw BusinessException.invalid("Cada sucursal debe aparecer una sola vez.");
      Values.id(assignment.roleId());
    }
    return new ProfileInput(
        name, username, input.active(), input.revision(), List.copyOf(input.assignments()));
  }

  private static long revision(String value) {
    if (value == null || !value.matches("[0-9]{1,19}"))
      throw BusinessException.invalid("Falta la versión del acceso. Vuelve a abrir la ficha.");
    try {
      return Long.parseLong(value);
    } catch (NumberFormatException ex) {
      throw BusinessException.invalid("La versión del acceso no es válida.");
    }
  }

  public static void validatePassword(String password) {
    if (password == null || password.isBlank() || password.codePointCount(0, password.length()) < 8)
      throw BusinessException.invalid(
          "Usa una contraseña de al menos 8 caracteres. Puede ser una frase fácil de recordar.");
    if (password.length() > 64
        || password.getBytes(StandardCharsets.UTF_8).length > 72
        || password.indexOf('\0') >= 0)
      throw BusinessException.invalid(
          "La contraseña es demasiado larga o contiene caracteres no válidos. Usa una frase más corta.");
  }
}
