package com.spiedopos.identity.application.port;

import com.spiedopos.identity.domain.UserManagement.*;

public interface UserManagementStore {
  boolean canManage(long actorId, long branchId);

  void requireManage(long actorId, long branchId);

  Options options(long actorId, long branchId);

  Page list(long actorId, long branchId, String query, int page, int size);

  Page list(long actorId, long branchId, String query, int page, int size, boolean includeInactive);

  User remove(long actorId, long branchId, long userId, long revision);

  User get(long actorId, long branchId, long userId);

  /** Escrituras atomicas: revalidar permiso tras serializar cambios, auditoria sin secretos. */
  User create(long actorId, long branchId, ProfileInput profile, String passwordHash);

  User update(
      long actorId, long branchId, long userId, long expectedRevision, ProfileInput profile);

  User resetPassword(
      long actorId, long branchId, long userId, long expectedRevision, String passwordHash);
}
