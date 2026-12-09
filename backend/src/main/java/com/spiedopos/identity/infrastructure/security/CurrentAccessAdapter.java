package com.spiedopos.identity.infrastructure.security;

import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.identity.application.AccessDenied;
import com.spiedopos.identity.application.IdentityService;
import com.spiedopos.identity.infrastructure.web.IdentitySessions;
import jakarta.servlet.http.HttpSession;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component
public class CurrentAccessAdapter implements CurrentAccess {
  private final IdentitySessions sessions;
  private final IdentityService identity;
  private final JdbcTemplate jdbc;

  public CurrentAccessAdapter(
      IdentitySessions sessions, IdentityService identity, JdbcTemplate jdbc) {
    this.sessions = sessions;
    this.identity = identity;
    this.jdbc = jdbc;
  }

  public Scope selected(long userId, HttpSession session) {
    var b = sessions.requireSelected(userId, session);
    return new Scope(userId, b.id(), b.permissions());
  }

  public void require(long userId, long branchId, String permission) {
    if (!identity.requireBranch(userId, branchId).permissions().contains(permission))
      throw new AccessDenied("Tu acceso no permite realizar ese cambio.");
  }

  public boolean canManageSharedCatalog(long userId) {
    long total =
        jdbc.queryForObject(
            "SELECT count(*) FROM sucursales s JOIN empresa e ON e.id=s.empresa_id WHERE s.activa AND e.activo",
            Long.class);
    long allowed =
        identity.branches(userId).stream()
            .filter(b -> b.permissions().contains("GESTIONAR_CATALOGO"))
            .count();
    return total > 0 && allowed == total;
  }

  public void requireSharedCatalog(long userId) {
    if (!canManageSharedCatalog(userId))
      throw new AccessDenied(
          "El catálogo y las recetas se comparten. Necesitas autorización en todas las sucursales activas para cambiarlos.");
  }
}
