package com.spiedopos.identity.infrastructure.persistence;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.spiedopos.identity.application.*;
import com.spiedopos.identity.application.port.UserManagementStore;
import com.spiedopos.identity.domain.UserManagement.*;
import com.spiedopos.platform.api.*;
import java.sql.*;
import java.util.*;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional(readOnly = true)
public class UserManagementAdapter implements UserManagementStore {
  private final JdbcTemplate jdbc;
  private final IdentityService identity;
  private final ObjectMapper json;
  // Serializa los cambios globales de identidad, incluida la proteccion del ultimo administrador.
  private static final long MANAGEMENT_LOCK = 754419003001L;
  private static final String ACTIVE_BRANCHES =
      "SELECT s.id FROM sucursales s JOIN empresa e ON e.id=s.empresa_id WHERE s.activa AND e.activo";

  public UserManagementAdapter(JdbcTemplate jdbc, IdentityService identity, ObjectMapper json) {
    this.jdbc = jdbc;
    this.identity = identity;
    this.json = json;
  }

  public boolean canManage(long actorId, long branchId) {
    var branches = identity.branches(actorId);
    long total =
        jdbc.queryForObject("SELECT count(*) FROM (" + ACTIVE_BRANCHES + ") b", Long.class);
    return total > 0
        && branches.stream()
            .anyMatch(b -> b.id() == branchId && b.permissions().contains("GESTIONAR_USUARIOS"))
        && branches.stream().filter(b -> b.permissions().contains("GESTIONAR_USUARIOS")).count()
            == total;
  }

  public void requireManage(long actorId, long branchId) {
    if (!canManage(actorId, branchId))
      throw new AccessDenied(
          "Administrar personas requiere autorización en todas las sucursales activas.");
  }

  private void writing(long actorId, long branchId) {
    jdbc.queryForObject("SELECT pg_advisory_xact_lock(?)", Object.class, MANAGEMENT_LOCK);
    requireManage(actorId, branchId);
    jdbc.queryForObject(
        "SELECT set_config('spiedo.usuario_id',?,true)", String.class, Long.toString(actorId));
  }

  public Options options(long actorId, long branchId) {
    requireManage(actorId, branchId);
    var branches =
        jdbc.query(
            "SELECT s.id,s.nombre FROM sucursales s JOIN empresa e ON e.id=s.empresa_id WHERE s.activa AND e.activo ORDER BY s.nombre,s.id",
            (rs, n) -> new Branch(rs.getLong(1), rs.getString(2)));
    var roles =
        jdbc.query(
            "SELECT id,codigo,nombre FROM roles WHERE codigo IN ('CAJERO','GERENTE','ADMIN') ORDER BY CASE codigo WHEN 'CAJERO' THEN 1 WHEN 'GERENTE' THEN 2 ELSE 3 END",
            (rs, n) -> new Role(rs.getLong(1), rs.getString(2), rs.getString(3)));
    return new Options(actorId, branches, roles);
  }

  private static final String USER_COLUMNS =
      "SELECT id,nombre_completo,usuario,activo,version_acceso,ultimo_acceso FROM usuarios";

  private User header(ResultSet rs, int n) throws SQLException {
    var last = rs.getTimestamp("ultimo_acceso");
    return new User(
        rs.getLong("id"),
        rs.getString("nombre_completo"),
        rs.getString("usuario"),
        rs.getBoolean("activo"),
        rs.getLong("version_acceso"),
        last == null ? null : last.toInstant(),
        List.of());
  }

  private List<User> withAssignments(List<User> users) {
    if (users.isEmpty()) return users;
    String placeholders = String.join(",", Collections.nCopies(users.size(), "?"));
    var args = users.stream().map(User::id).toArray();
    var grouped = new HashMap<Long, List<Assignment>>();
    jdbc.query(
        "SELECT us.*,s.nombre sucursal,r.codigo rol_codigo,r.nombre rol_nombre,(s.activa AND e.activo) sucursal_activa FROM usuario_sucursales us JOIN sucursales s ON s.id=us.sucursal_id JOIN empresa e ON e.id=s.empresa_id JOIN roles r ON r.id=us.rol_id WHERE r.codigo<>'COCINA' AND us.usuario_id IN ("
            + placeholders
            + ") ORDER BY s.nombre,s.id",
        (org.springframework.jdbc.core.RowCallbackHandler)
            rs ->
                grouped
                    .computeIfAbsent(rs.getLong("usuario_id"), key -> new ArrayList<>())
                    .add(
                        new Assignment(
                            rs.getLong("sucursal_id"),
                            rs.getString("sucursal"),
                            rs.getLong("rol_id"),
                            rs.getString("rol_codigo"),
                            rs.getString("rol_nombre"),
                            rs.getBoolean("activo"),
                            rs.getBoolean("sucursal_activa"))),
        args);
    return users.stream()
        .map(
            u ->
                new User(
                    u.id(),
                    u.fullName(),
                    u.username(),
                    u.active(),
                    u.revision(),
                    u.lastLogin(),
                    List.copyOf(grouped.getOrDefault(u.id(), List.of()))))
        .toList();
  }

  public Page list(long actorId, long branchId, String query, int page, int size) {
    return list(actorId, branchId, query, page, size, true);
  }

  public Page list(
      long actorId, long branchId, String query, int page, int size, boolean includeInactive) {
    requireManage(actorId, branchId);
    String q =
        query == null ? "" : query.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    String like = "%" + q + "%";
    var users =
        jdbc.query(
            USER_COLUMNS
                + " WHERE (? OR activo) AND NOT EXISTS(SELECT 1 FROM cuentas_mostrador cm WHERE cm.usuario_id=usuarios.id) AND (nombre_completo ILIKE ? OR usuario ILIKE ?) ORDER BY lower(nombre_completo),id LIMIT ? OFFSET ?",
            this::header,
            includeInactive,
            like,
            like,
            size,
            (long) page * size);
    long total =
        jdbc.queryForObject(
            "SELECT count(*) FROM usuarios WHERE (? OR activo) AND NOT EXISTS(SELECT 1 FROM cuentas_mostrador cm WHERE cm.usuario_id=usuarios.id) AND (nombre_completo ILIKE ? OR usuario ILIKE ?)",
            Long.class,
            includeInactive,
            like,
            like);
    return new Page(withAssignments(users), page, size, total);
  }

  private User view(long id) {
    var rows =
        jdbc.query(
            USER_COLUMNS
                + " WHERE id=? AND NOT EXISTS(SELECT 1 FROM cuentas_mostrador cm WHERE cm.usuario_id=usuarios.id)",
            this::header,
            id);
    if (rows.isEmpty()) throw BusinessException.missing();
    return withAssignments(rows).getFirst();
  }

  @Transactional
  public User remove(long actorId, long branchId, long userId, long revision) {
    writing(actorId, branchId);
    if (actorId == userId)
      throw BusinessException.invalid(
          "No puedes eliminar tu propia cuenta mientras la estás usando.");
    if (jdbc.queryForList("SELECT id FROM usuarios WHERE id=? FOR UPDATE", Long.class, userId)
        .isEmpty()) throw BusinessException.missing();
    var old = view(userId);
    if (!old.active()) return old;
    if (old.revision() != revision) throw BusinessException.conflict();
    if (Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS(SELECT 1 FROM turnos_caja WHERE usuario_id=? AND estado='ABIERTO')",
            Boolean.class,
            userId)))
      throw new BusinessException(
          BusinessException.Kind.CONFLICT,
          "Esta persona tiene un turno de caja abierto. Ciérralo antes de eliminar su acceso.");
    jdbc.update(
        "UPDATE usuarios SET activo=false,version_acceso=version_acceso+1 WHERE id=?", userId);
    retainAdministrator();
    var next = view(userId);
    audit(actorId, branchId, old, next, false);
    return next;
  }

  public User get(long actorId, long branchId, long userId) {
    requireManage(actorId, branchId);
    return view(userId);
  }

  private User locked(long id, long revision) {
    if (jdbc.queryForList("SELECT id FROM usuarios WHERE id=? FOR UPDATE", Long.class, id)
        .isEmpty()) throw BusinessException.missing();
    var old = view(id);
    if (old.revision() != revision) throw BusinessException.conflict();
    return old;
  }

  private void references(ProfileInput profile) {
    for (var assignment : profile.assignments()) {
      boolean valid =
          Boolean.TRUE.equals(
              jdbc.queryForObject(
                  "SELECT EXISTS(SELECT 1 FROM sucursales s JOIN empresa e ON e.id=s.empresa_id CROSS JOIN roles r WHERE s.id=? AND s.activa AND e.activo AND r.id=? AND r.codigo IN ('CAJERO','GERENTE','ADMIN'))",
                  Boolean.class,
                  Values.id(assignment.branchId()),
                  Values.id(assignment.roleId())));
      if (!valid)
        throw BusinessException.invalid("Selecciona una sucursal activa y un trabajo válido.");
    }
  }

  private void assignments(long userId, ProfileInput profile) {
    jdbc.update(
        "UPDATE usuario_sucursales SET activo=false WHERE usuario_id=? AND activo AND sucursal_id IN ("
            + ACTIVE_BRANCHES
            + ")",
        userId);
    for (var assignment : profile.assignments())
      jdbc.update(
          "INSERT INTO usuario_sucursales(usuario_id,sucursal_id,rol_id,activo) VALUES(?,?,?,true) ON CONFLICT(usuario_id,sucursal_id) DO UPDATE SET rol_id=excluded.rol_id,activo=true",
          userId,
          Values.id(assignment.branchId()),
          Values.id(assignment.roleId()));
  }

  private void retainAdministrator() {
    boolean exists =
        Boolean.TRUE.equals(
            jdbc.queryForObject(
                """
      SELECT EXISTS(SELECT 1 FROM usuarios u WHERE u.activo AND NOT EXISTS(
        SELECT 1 FROM sucursales s JOIN empresa e ON e.id=s.empresa_id WHERE s.activa AND e.activo AND NOT EXISTS(
          SELECT 1 FROM usuario_sucursales us JOIN rol_permisos rp ON rp.rol_id=us.rol_id JOIN permisos p ON p.id=rp.permiso_id
          WHERE us.usuario_id=u.id AND us.sucursal_id=s.id AND us.activo AND p.codigo='GESTIONAR_USUARIOS')))
      """,
                Boolean.class));
    if (!exists)
      throw new BusinessException(
          BusinessException.Kind.CONFLICT,
          "Debes conservar al menos un administrador activo con acceso a todas las sucursales.");
  }

  private void audit(long actorId, long branchId, User old, User next, boolean passwordChanged) {
    try {
      jdbc.update(
          "INSERT INTO registro_eventos_auditoria(sucursal_id,usuario_id,tabla_afectada,registro_id,accion,datos_anteriores,datos_nuevos) VALUES(?,?,'usuarios',?,?,?::jsonb,?::jsonb || jsonb_build_object('passwordChanged',?::boolean))",
          branchId,
          actorId,
          Long.toString(next.id()),
          old == null ? "INSERT" : "UPDATE",
          old == null ? null : json.writeValueAsString(old),
          json.writeValueAsString(next),
          passwordChanged);
    } catch (JsonProcessingException ex) {
      throw new IllegalStateException("No se pudo registrar la auditoría del acceso.");
    }
  }

  private BusinessException duplicate() {
    return new BusinessException(
        BusinessException.Kind.CONFLICT,
        "Ese usuario ya existe. Búscalo en la lista o elige otro nombre de usuario.");
  }

  @Transactional
  public User create(long actorId, long branchId, ProfileInput profile, String passwordHash) {
    writing(actorId, branchId);
    references(profile);
    long id;
    try {
      id =
          jdbc.queryForObject(
              "INSERT INTO usuarios(nombre_completo,usuario,clave_hash,activo) VALUES(?,?,?,?) RETURNING id",
              Long.class,
              profile.fullName(),
              profile.username(),
              passwordHash,
              profile.active());
    } catch (DuplicateKeyException ex) {
      throw duplicate();
    }
    assignments(id, profile);
    var next = view(id);
    audit(actorId, branchId, null, next, true);
    return next;
  }

  @Transactional
  public User update(
      long actorId, long branchId, long userId, long expectedRevision, ProfileInput profile) {
    writing(actorId, branchId);
    var old = locked(userId, expectedRevision);
    references(profile);
    try {
      jdbc.update(
          "UPDATE usuarios SET nombre_completo=?,usuario=?,activo=?,version_acceso=version_acceso+1 WHERE id=?",
          profile.fullName(),
          profile.username(),
          profile.active(),
          userId);
    } catch (DuplicateKeyException ex) {
      throw duplicate();
    }
    assignments(userId, profile);
    retainAdministrator();
    var next = view(userId);
    audit(actorId, branchId, old, next, false);
    return next;
  }

  @Transactional
  public User resetPassword(
      long actorId, long branchId, long userId, long expectedRevision, String passwordHash) {
    writing(actorId, branchId);
    var old = locked(userId, expectedRevision);
    jdbc.update(
        "UPDATE usuarios SET clave_hash=?,version_acceso=version_acceso+1 WHERE id=?",
        passwordHash,
        userId);
    var next = view(userId);
    audit(actorId, branchId, old, next, true);
    return next;
  }
}
