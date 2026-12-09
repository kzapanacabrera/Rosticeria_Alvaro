package com.spiedopos.identity.infrastructure.persistence;

import com.spiedopos.identity.application.port.*;
import com.spiedopos.identity.domain.AccountSecurity.*;
import java.security.MessageDigest;
import java.sql.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional(readOnly = true)
public class AccountSecurityAdapter implements AccountSecurityStore {
  private final JdbcTemplate jdbc;
  private final RecoveryCodes codes;
  private static final String OWNERS =
      """
      SELECT u.* FROM usuarios u WHERE u.activo
      AND NOT EXISTS(SELECT 1 FROM cuentas_mostrador cm WHERE cm.usuario_id=u.id)
      AND EXISTS(SELECT 1 FROM usuario_sucursales us JOIN sucursales s ON s.id=us.sucursal_id AND s.activa
        JOIN empresa e ON e.id=s.empresa_id AND e.activo JOIN rol_permisos rp ON rp.rol_id=us.rol_id
        JOIN permisos p ON p.id=rp.permiso_id WHERE us.usuario_id=u.id AND us.activo AND p.codigo='GESTIONAR_USUARIOS')
      """;

  public AccountSecurityAdapter(JdbcTemplate jdbc, RecoveryCodes codes) {
    this.jdbc = jdbc;
    this.codes = codes;
  }

  private Owner map(ResultSet rs, int n) throws SQLException {
    var verified = rs.getTimestamp("email_verificado_at");
    return new Owner(
        rs.getLong("id"),
        rs.getString("usuario"),
        rs.getString("nombre_completo"),
        rs.getString("clave_hash"),
        rs.getLong("version_acceso"),
        rs.getString("email"),
        verified == null ? null : verified.toInstant());
  }

  private Optional<Owner> load(long id, boolean lock) {
    return jdbc
        .query(OWNERS + " AND u.id=?" + (lock ? " FOR UPDATE OF u" : ""), this::map, id)
        .stream()
        .findFirst();
  }

  public Optional<Owner> owner(long id) {
    return load(id, false);
  }

  public Optional<Owner> recoveryOwner(String username, String email) {
    return jdbc
        .query(
            OWNERS
                + " AND lower(u.usuario)=? AND lower(u.email)=? AND u.email_verificado_at IS NOT NULL",
            this::map,
            username,
            email)
        .stream()
        .findFirst();
  }

  @Transactional
  public boolean takeLimit(String key, int max, int windowSeconds, int cooldownSeconds) {
    return !jdbc.queryForList(
            """
        INSERT INTO identidad_limites(clave,ventana_at,contador,ultimo_at) VALUES(?,clock_timestamp(),1,clock_timestamp())
        ON CONFLICT(clave) DO UPDATE SET
         ventana_at=CASE WHEN identidad_limites.ventana_at<=clock_timestamp()-make_interval(secs=>?) THEN clock_timestamp() ELSE identidad_limites.ventana_at END,
         contador=CASE WHEN identidad_limites.ventana_at<=clock_timestamp()-make_interval(secs=>?) THEN 1 ELSE identidad_limites.contador+1 END,
         ultimo_at=clock_timestamp()
        WHERE identidad_limites.ventana_at<=clock_timestamp()-make_interval(secs=>?)
          OR (identidad_limites.contador<? AND identidad_limites.ultimo_at<=clock_timestamp()-make_interval(secs=>?))
        RETURNING clave
        """,
            String.class,
            key,
            windowSeconds,
            windowSeconds,
            windowSeconds,
            max,
            cooldownSeconds)
        .isEmpty();
  }

  @Transactional
  public boolean createCode(Owner expected, Code code) {
    var current = load(expected.id(), true);
    if (current.isEmpty() || current.get().version() != expected.version()) return false;
    if (code.purpose().equals("RECUPERAR_CLAVE")
        && (current.get().verifiedAt() == null
            || !code.email().equalsIgnoreCase(current.get().email()))) return false;
    var previous =
        jdbc.queryForList(
            "SELECT usuario_id,finalidad,email_destino,version_acceso FROM identidad_codigos WHERE id=?",
            code.id());
    if (!previous.isEmpty()) {
      var row = previous.getFirst();
      return ((Number) row.get("usuario_id")).longValue() == expected.id()
          && code.purpose().equals(row.get("finalidad"))
          && code.email().equals(row.get("email_destino"))
          && code.version() == ((Number) row.get("version_acceso")).longValue();
    }
    invalidate(expected.id(), code.purpose());
    jdbc.update(
        "INSERT INTO identidad_codigos(id,usuario_id,finalidad,email_destino,codigo_mac,version_acceso,vence_at) VALUES(?,?,?,?,?,?,?)",
        code.id(),
        code.userId(),
        code.purpose(),
        code.email(),
        code.mac(),
        code.version(),
        Timestamp.from(code.expiresAt()));
    jdbc.update(
        "INSERT INTO identidad_correo_cola(id,contenido_cifrado) VALUES(?,?)",
        code.id(),
        code.encrypted());
    return true;
  }

  private void invalidate(long id, String purpose) {
    jdbc.update(
        "UPDATE identidad_codigos SET consumido_at=clock_timestamp() WHERE usuario_id=? AND consumido_at IS NULL AND (?::text IS NULL OR finalidad=?)",
        id,
        purpose,
        purpose);
    jdbc.update(
        "UPDATE identidad_correo_cola q SET estado='ERROR',contenido_cifrado=NULL,ultimo_error='INVALIDADO',lease_id=NULL FROM identidad_codigos c WHERE c.id=q.id AND c.usuario_id=? AND c.consumido_at IS NOT NULL AND q.estado IN ('PENDIENTE','ENVIANDO')",
        id);
  }

  private boolean same(Owner old, Owner current) {
    return old.version() == current.version() && old.passwordHash().equals(current.passwordHash());
  }

  private void context(long id) {
    jdbc.queryForObject(
        "SELECT set_config('spiedo.usuario_id',?,true)", String.class, Long.toString(id));
  }

  private void audit(long id, boolean password, boolean email) {
    jdbc.update(
        "INSERT INTO registro_eventos_auditoria(usuario_id,tabla_afectada,registro_id,accion,datos_nuevos) VALUES(?,'usuarios',?,'UPDATE',jsonb_build_object('passwordChanged',?::boolean,'recoveryEmailChanged',?::boolean))",
        id,
        Long.toString(id),
        password,
        email);
  }

  @Transactional
  public boolean changePassword(Owner expected, String hash) {
    var current = load(expected.id(), true);
    if (current.isEmpty() || !same(expected, current.get())) return false;
    context(expected.id());
    jdbc.update(
        "UPDATE usuarios SET clave_hash=?,version_acceso=version_acceso+1 WHERE id=?",
        hash,
        expected.id());
    invalidate(expected.id(), null);
    audit(expected.id(), true, false);
    return true;
  }

  private Map<String, Object> validCode(Owner account, UUID id, String purpose, String value) {
    var rows =
        jdbc.queryForList(
            "SELECT *,vence_at>clock_timestamp() vigente FROM identidad_codigos WHERE id=? AND usuario_id=? AND finalidad=? FOR UPDATE",
            id,
            account.id(),
            purpose);
    if (rows.isEmpty()) return null;
    var row = rows.getFirst();
    if (row.get("consumido_at") != null
        || !Boolean.TRUE.equals(row.get("vigente"))
        || ((Number) row.get("intentos")).intValue() >= 5
        || ((Number) row.get("version_acceso")).longValue() != account.version()) return null;
    if (!value.matches("[0-9]{6}")
        || !MessageDigest.isEqual((byte[]) row.get("codigo_mac"), codes.mac(id, purpose, value))) {
      jdbc.update(
          "UPDATE identidad_codigos SET intentos=intentos+1,consumido_at=CASE WHEN intentos+1>=5 THEN clock_timestamp() ELSE NULL END WHERE id=?",
          id);
      return null;
    }
    return row;
  }

  @Transactional
  public boolean verifyEmail(long actorId, UUID id, String value) {
    var account = load(actorId, true);
    if (account.isEmpty()) return false;
    var row = validCode(account.get(), id, "VERIFICAR_CORREO", value);
    if (row == null) return false;
    String email = (String) row.get("email_destino");
    // No se confirma un correo ya perteneciente a otra cuenta verificada.
    jdbc.queryForObject(
        "SELECT pg_advisory_xact_lock(hashtextextended(?,104))", Object.class, email);
    if (Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS(SELECT 1 FROM usuarios WHERE lower(email)=? AND email_verificado_at IS NOT NULL AND id<>?)",
            Boolean.class,
            email,
            actorId))) return false;
    context(actorId);
    jdbc.update(
        "UPDATE usuarios SET email=?,email_verificado_at=clock_timestamp(),version_acceso=version_acceso+1 WHERE id=?",
        email,
        actorId);
    invalidate(actorId, null);
    audit(actorId, false, true);
    return true;
  }

  @Transactional
  public boolean resetPassword(UUID id, String value, String hash) {
    var ids =
        jdbc.queryForList(
            "SELECT usuario_id FROM identidad_codigos WHERE id=? AND finalidad='RECUPERAR_CLAVE'",
            Long.class,
            id);
    if (ids.isEmpty()) return false;
    var account = load(ids.getFirst(), true);
    if (account.isEmpty() || account.get().verifiedAt() == null) return false;
    var row = validCode(account.get(), id, "RECUPERAR_CLAVE", value);
    if (row == null || !((String) row.get("email_destino")).equalsIgnoreCase(account.get().email()))
      return false;
    long actor = account.get().id();
    context(actor);
    jdbc.update(
        "UPDATE usuarios SET clave_hash=?,version_acceso=version_acceso+1 WHERE id=?", hash, actor);
    invalidate(actor, null);
    audit(actor, true, false);
    return true;
  }
}
