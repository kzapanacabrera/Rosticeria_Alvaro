package com.spiedopos.cash.infrastructure.counter;

import com.spiedopos.cash.api.CounterCash;
import com.spiedopos.identity.api.*;
import com.spiedopos.platform.api.*;
import java.math.BigDecimal;
import java.sql.*;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class CounterCashAdapter implements CounterCash {
  private final JdbcTemplate jdbc;
  private final CounterIdentity identities;
  private final CurrentAccess access;
  private final com.spiedopos.cash.api.CounterTreasury treasury;
  private static final String SELECT =
      """
      SELECT t.* FROM turnos_caja t JOIN cajas c ON c.id=t.caja_id
      JOIN cuentas_mostrador cm ON cm.sucursal_id=t.sucursal_id AND cm.usuario_id=t.usuario_id
      WHERE c.codigo='MOSTRADOR_WEB' AND t.sucursal_id=?
      """;

  public CounterCashAdapter(
      JdbcTemplate jdbc,
      CounterIdentity identities,
      CurrentAccess access,
      com.spiedopos.cash.api.CounterTreasury treasury) {
    this.jdbc = jdbc;
    this.identities = identities;
    this.access = access;
    this.treasury = treasury;
  }

  private Turn map(ResultSet rs, int n) throws SQLException {
    return new Turn(
        rs.getLong("id"),
        rs.getLong("sucursal_id"),
        rs.getLong("usuario_id"),
        rs.getTimestamp("fecha_apertura").toInstant(),
        rs.getString("estado"));
  }

  public Turn current(long branchId) {
    var rows = jdbc.query(SELECT + " AND t.estado='ABIERTO'", this::map, branchId);
    return rows.isEmpty() ? null : rows.getFirst();
  }

  private void context(long actor) {
    jdbc.queryForObject(
        "SELECT set_config('spiedo.usuario_id',?,true)", String.class, Long.toString(actor));
  }

  @Transactional
  public Turn open(long branchId, BigDecimal opening, UUID key) {
    jdbc.queryForObject(
        "SELECT pg_advisory_xact_lock(hashtextextended('mostrador-caja-'||?::text,103))",
        Object.class,
        branchId);
    var previous = jdbc.query(SELECT + " AND t.clave_apertura=?", this::map, branchId, key);
    if (!previous.isEmpty()) {
      var old = previous.getFirst();
      var actual =
          jdbc.queryForObject(
              "SELECT coalesce(efectivo_contado_apertura,monto_apertura) FROM turnos_caja WHERE id=?",
              BigDecimal.class,
              old.id());
      if (actual.compareTo(opening) != 0)
        throw conflict("Esa apertura ya se registró con otro importe.");
      return old;
    }
    if (current(branchId) != null)
      throw conflict("La caja ya está abierta. Actualiza la pantalla para atender.");
    long actor = identities.actorForBranch(branchId);
    context(actor);
    access.require(actor, branchId, "ABRIR_TURNO_CAJA");
    jdbc.update(
        "INSERT INTO cajas(sucursal_id,codigo,nombre) VALUES(?,'MOSTRADOR_WEB','Mostrador') ON CONFLICT(sucursal_id,codigo) DO NOTHING",
        branchId);
    long box =
        jdbc.queryForObject(
            "SELECT id FROM cajas WHERE sucursal_id=? AND codigo='MOSTRADOR_WEB' AND activa",
            Long.class,
            branchId);
    BigDecimal before = opening.add(treasury.cashBeforeOpening(branchId));
    if (before.signum() < 0)
      throw BusinessException.invalid(
          "Revisa el efectivo contado y los movimientos anteriores a la apertura.");
    long id =
        jdbc.queryForObject(
            "INSERT INTO turnos_caja(sucursal_id,caja_id,usuario_id,monto_apertura,clave_apertura,efectivo_contado_apertura) VALUES(?,?,?,?,?,?) RETURNING id",
            Long.class,
            branchId,
            box,
            actor,
            before,
            key,
            opening);
    treasury.attachToday(branchId, id);
    return jdbc.query(SELECT + " AND t.id=?", this::map, branchId, id).getFirst();
  }

  @Transactional
  public Turn lockOpen(long branchId, long turnId) {
    var rows = jdbc.query(SELECT + " AND t.id=? FOR UPDATE OF t", this::map, branchId, turnId);
    if (rows.isEmpty() || !rows.getFirst().state().equals("ABIERTO"))
      throw conflict("La caja de este pedido ya cerró. Actualiza la pantalla antes de cobrar.");
    return rows.getFirst();
  }

  private BigDecimal signed(String value, String label) {
    boolean negative = value != null && value.startsWith("-");
    var amount = Values.decimal(negative ? value.substring(1) : value, 12, 2, false, label);
    return negative ? amount.negate() : amount;
  }

  public record Counts(String cash, String qr, String card, String other, String notes) {}

  public record Closed(long id, Instant closedAt, String closedBy) {}

  @Transactional
  public Closed close(CurrentAccess.Scope scope, long turnId, Counts body) {
    access.require(scope.userId(), scope.branchId(), "CERRAR_TURNO_CAJA");
    var amounts =
        List.of(
            Values.decimal(body.cash(), 12, 2, false, "Efectivo contado"),
            signed(body.qr(), "QR confirmado"),
            signed(body.card(), "Tarjeta confirmada"),
            signed(body.other(), "Otros medios"));
    String notes = Values.optional(body.notes(), 2000);
    var rows =
        jdbc.query(SELECT + " AND t.id=? FOR UPDATE OF t", this::map, scope.branchId(), turnId);
    if (rows.isEmpty()) throw BusinessException.missing();
    var turn = rows.getFirst();
    var methods = List.of("EFECTIVO", "QR", "TARJETA", "OTRO");
    if (!turn.state().equals("ABIERTO")) {
      Long closedBy =
          jdbc.queryForObject(
              "SELECT usuario_cerro_id FROM turnos_caja WHERE id=?", Long.class, turnId);
      boolean equal = Objects.equals(closedBy, scope.userId());
      for (int i = 0; i < 4; i++) {
        var actual =
            jdbc.queryForObject(
                "SELECT monto_declarado FROM arqueos_medios_pago WHERE turno_caja_id=? AND tipo_agrupacion=?",
                BigDecimal.class,
                turnId,
                methods.get(i));
        equal &= actual != null && actual.compareTo(amounts.get(i)) == 0;
      }
      if (!equal) throw conflict("Esta caja ya se cerró. No se modificó el cierre anterior.");
      return closed(turnId);
    }
    context(scope.userId());
    for (int i = 0; i < 4; i++)
      jdbc.update(
          "INSERT INTO arqueos_medios_pago(turno_caja_id,tipo_agrupacion,monto_declarado) VALUES(?,?,?)",
          turnId,
          methods.get(i),
          amounts.get(i));
    jdbc.update(
        "UPDATE turnos_caja SET estado='CERRADO',usuario_cerro_id=?,observaciones_cierre=? WHERE id=?",
        scope.userId(),
        notes,
        turnId);
    return closed(turnId);
  }

  private Closed closed(long id) {
    return jdbc.query(
            "SELECT t.id,t.fecha_cierre,u.nombre_completo FROM turnos_caja t JOIN usuarios u ON u.id=t.usuario_cerro_id WHERE t.id=?",
            (rs, n) -> new Closed(rs.getLong(1), rs.getTimestamp(2).toInstant(), rs.getString(3)),
            id)
        .getFirst();
  }

  private BusinessException conflict(String message) {
    return new BusinessException(BusinessException.Kind.CONFLICT, message);
  }
}
