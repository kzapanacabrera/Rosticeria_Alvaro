package com.spiedopos.identity.infrastructure.persistence;

import com.spiedopos.identity.application.port.IdentityStore;
import com.spiedopos.identity.domain.Account;
import com.spiedopos.identity.domain.BranchAccess;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional(readOnly = true)
public class IdentityStoreAdapter implements IdentityStore {
  private final UserRepository users;
  private final JdbcTemplate jdbc;

  public IdentityStoreAdapter(UserRepository users, JdbcTemplate jdbc) {
    this.users = users;
    this.jdbc = jdbc;
  }

  private Account account(UserEntity u) {
    return new Account(
        u.getId(),
        u.getUsername(),
        u.getFullName(),
        u.getPasswordHash(),
        u.isActive(),
        u.getAccessVersion());
  }

  public Optional<Account> findByUsername(String username) {
    return users
        .findByUsernameIgnoreCase(username)
        .filter(
            u ->
                !Boolean.TRUE.equals(
                    jdbc.queryForObject(
                        "SELECT EXISTS(SELECT 1 FROM cuentas_mostrador WHERE usuario_id=?)",
                        Boolean.class,
                        u.getId())))
        .map(this::account);
  }

  public Optional<Account> findById(long id) {
    return users.findById(id).map(this::account);
  }

  public List<BranchAccess> branches(long userId) {
    return jdbc.query(
        """
            SELECT s.id,s.nombre,r.codigo,r.nombre AS rol_nombre,
                   coalesce(array_agg(p.codigo ORDER BY p.codigo) FILTER (WHERE p.codigo IS NOT NULL),ARRAY[]::varchar[]) AS permisos
            FROM usuario_sucursales us
            JOIN usuarios u ON u.id=us.usuario_id AND u.activo
            JOIN sucursales s ON s.id=us.sucursal_id AND s.activa
            JOIN empresa e ON e.id=s.empresa_id AND e.activo
            JOIN roles r ON r.id=us.rol_id
            LEFT JOIN rol_permisos rp ON rp.rol_id=r.id
            LEFT JOIN permisos p ON p.id=rp.permiso_id
            WHERE us.usuario_id=? AND us.activo AND r.codigo<>'COCINA'
            GROUP BY s.id,s.nombre,r.codigo,r.nombre ORDER BY s.nombre,s.id
            """,
        (rs, row) ->
            new BranchAccess(
                rs.getLong("id"),
                rs.getString("nombre"),
                rs.getString("codigo"),
                rs.getString("rol_nombre"),
                new HashSet<>(Arrays.asList((String[]) rs.getArray("permisos").getArray()))),
        userId);
  }

  @Transactional
  public void recordLogin(long userId) {
    jdbc.queryForObject(
        "SELECT set_config('spiedo.usuario_id',?,true)", String.class, Long.toString(userId));
    jdbc.update("UPDATE usuarios SET ultimo_acceso=clock_timestamp() WHERE id=?", userId);
  }
}
