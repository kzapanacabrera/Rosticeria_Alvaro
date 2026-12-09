package com.spiedopos.identity.infrastructure.persistence;

import com.spiedopos.identity.api.CounterIdentity;
import com.spiedopos.platform.api.BusinessException;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CounterIdentityAdapter implements CounterIdentity {
  private final JdbcTemplate jdbc;
  private final PasswordEncoder encoder;

  public CounterIdentityAdapter(JdbcTemplate jdbc, PasswordEncoder encoder) {
    this.jdbc = jdbc;
    this.encoder = encoder;
  }

  @Transactional
  public long actorForBranch(long branchId) {
    jdbc.queryForObject(
        "SELECT pg_advisory_xact_lock(hashtextextended('mostrador-identidad-'||?::text,103))",
        Object.class,
        branchId);
    boolean active =
        Boolean.TRUE.equals(
            jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM sucursales s JOIN empresa e ON e.id=s.empresa_id WHERE s.id=? AND s.activa AND e.activo)",
                Boolean.class,
                branchId));
    if (!active) throw BusinessException.missing();
    var actors =
        jdbc.queryForList(
            "SELECT usuario_id FROM cuentas_mostrador WHERE sucursal_id=?", Long.class, branchId);
    if (!actors.isEmpty()) return actors.getFirst();
    long actor =
        jdbc.queryForObject(
            "INSERT INTO usuarios(nombre_completo,usuario,clave_hash) VALUES('Mostrador sin identificación',?,?) RETURNING id",
            Long.class,
            "mostrador-" + UUID.randomUUID(),
            encoder.encode(UUID.randomUUID().toString() + UUID.randomUUID()));
    jdbc.update(
        "INSERT INTO usuario_sucursales(usuario_id,sucursal_id,rol_id) SELECT ?,?,id FROM roles WHERE codigo='MOSTRADOR'",
        actor,
        branchId);
    jdbc.update(
        "INSERT INTO cuentas_mostrador(sucursal_id,usuario_id) VALUES(?,?)", branchId, actor);
    return actor;
  }
}
