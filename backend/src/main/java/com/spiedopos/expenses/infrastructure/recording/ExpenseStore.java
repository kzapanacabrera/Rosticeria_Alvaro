package com.spiedopos.expenses.infrastructure.recording;

import com.spiedopos.cash.api.CounterCash;
import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.platform.api.*;
import com.spiedopos.platform.api.ReportPeriod;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.*;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Gastos V3 y, solo cuando corresponde, su egreso de caja en la misma transacción. */
@Service
@Transactional(readOnly = true)
public class ExpenseStore {
  public record Input(
      String operationId,
      String categoryId,
      String date,
      String concept,
      String amount,
      String disbursement,
      String receipt) {}

  public record Category(long id, String name) {}

  public record Metadata(List<Category> categories, boolean canRecord) {}

  public record Expense(
      long id,
      UUID operationId,
      long categoryId,
      String category,
      String date,
      String concept,
      BigDecimal amount,
      String disbursement,
      String receipt,
      BigDecimal paid,
      BigDecimal outstanding,
      boolean voided) {}

  public record Page(List<Expense> items, int page, int size, long total) {}

  private final JdbcTemplate jdbc;
  private final CurrentAccess access;
  private final CounterCash cash;
  private final OperationJournal journal;

  public ExpenseStore(
      JdbcTemplate jdbc, CurrentAccess access, CounterCash cash, OperationJournal journal) {
    this.jdbc = jdbc;
    this.access = access;
    this.cash = cash;
    this.journal = journal;
  }

  private void allowed(CurrentAccess.Scope s) {
    access.require(s.userId(), s.branchId(), "VER_MARGENES_UTILIDAD");
    access.require(s.userId(), s.branchId(), "VER_COSTOS_REALES");
  }

  private static final String SELECT =
      """
      SELECT g.*,c.nombre categoria,
        CASE WHEN g.medio_desembolso='PENDIENTE' THEN (SELECT coalesce(sum(monto),0) FROM v_pagos_administrativos_vigentes WHERE gasto_id=g.id) ELSE g.monto END pagado,
        EXISTS(SELECT 1 FROM reversiones_gasto WHERE gasto_id=g.id) anulado
      FROM gastos_operativos g JOIN categorias_gasto c ON c.id=g.categoria_id
      WHERE g.sucursal_id=?
      """;

  private Expense map(java.sql.ResultSet r, int n) throws SQLException {
    return new Expense(
        r.getLong("id"),
        r.getObject("clave_operacion", UUID.class),
        r.getLong("categoria_id"),
        r.getString("categoria"),
        r.getDate("fecha_devengo").toString(),
        r.getString("concepto"),
        r.getBigDecimal("monto"),
        r.getString("medio_desembolso"),
        r.getString("comprobante"),
        r.getBigDecimal("pagado"),
        r.getBoolean("anulado")
            ? BigDecimal.ZERO
            : r.getBigDecimal("monto").subtract(r.getBigDecimal("pagado")),
        r.getBoolean("anulado"));
  }

  public Expense get(CurrentAccess.Scope s, long id) {
    allowed(s);
    var rows = jdbc.query(SELECT + " AND g.id=?", this::map, s.branchId(), id);
    if (rows.isEmpty()) throw BusinessException.missing();
    return rows.getFirst();
  }

  public record VoidInput(String operationId, String mode, String reason, String reference) {}

  public OperationJournal.Result voidOperation(CurrentAccess.Scope s, String key) {
    allowed(s);
    return journal.find(s.branchId(), s.userId(), "GASTO_ANULAR", key);
  }

  @Transactional
  public OperationJournal.Result voidExpense(CurrentAccess.Scope s, long id, VoidInput i) {
    allowed(s);
    access.require(s.userId(), s.branchId(), "AUTORIZAR_RETIRO");
    if (i == null) throw BusinessException.invalid("Completa la corrección.");
    var key = journal.key(i.operationId());
    String reason = Values.text(i.reason(), 500, "Motivo");
    String reference = Values.optional(i.reference(), 250);
    String mode = Objects.toString(i.mode(), "");
    if (!Set.of("CAJA", "BANCO", "NINGUNO").contains(mode))
      throw BusinessException.invalid("Selecciona dónde se recuperó el dinero.");
    if (mode.equals("BANCO") && reference == null)
      throw BusinessException.invalid("Anota la referencia del dinero recuperado.");
    var content = Map.of("expense", id, "input", i);
    Long old = journal.begin(s.branchId(), s.userId(), "GASTO_ANULAR", key, content);
    if (old != null) return new OperationJournal.Result(key, "GASTO_ANULAR", old);
    CounterCash.Turn turn = null;
    if (mode.equals("CAJA")) {
      turn = cash.current(s.branchId());
      if (turn == null)
        throw BusinessException.invalid("Abre la caja para registrar el dinero recuperado.");
      cash.lockOpen(s.branchId(), turn.id());
    }
    if (jdbc.queryForList(
            "SELECT id FROM gastos_operativos WHERE id=? AND sucursal_id=? FOR UPDATE",
            id,
            s.branchId())
        .isEmpty()) throw BusinessException.missing();
    var expense = get(s, id);
    if (expense.voided()) throw BusinessException.invalid("Este gasto ya fue anulado.");
    if (mode.equals("NINGUNO") != (expense.paid().signum() == 0))
      throw BusinessException.invalid(
          "Si el gasto tiene pagos, recupera ese dinero antes de anularlo y registra dónde lo recibiste.");
    journal.actor(s.userId());
    Long movement = null;
    if (turn != null)
      movement =
          jdbc.queryForObject(
              "INSERT INTO movimientos_caja(turno_caja_id,sucursal_id,usuario_id,usuario_autorizo_id,tipo,monto,concepto,comprobante_adjunto,clave_idempotencia) VALUES(?,?,?,?,'INGRESO_EXTRA',?,?,?,?) RETURNING id",
              Long.class,
              turn.id(),
              s.branchId(),
              s.userId(),
              s.userId(),
              expense.paid(),
              "Recuperación del gasto #" + id + ": " + reason,
              reference,
              key);
    long reversal =
        jdbc.queryForObject(
            "INSERT INTO reversiones_gasto(gasto_id,sucursal_id,usuario_id,monto_recuperado,medio,motivo,referencia,movimiento_caja_id,clave) VALUES(?,?,?,?,?,?,?,?,?) RETURNING id",
            Long.class,
            id,
            s.branchId(),
            s.userId(),
            expense.paid(),
            mode,
            reason,
            reference,
            movement,
            key);
    return journal.finish(s.branchId(), s.userId(), "GASTO_ANULAR", key, content, reversal);
  }

  public Metadata metadata(CurrentAccess.Scope s) {
    allowed(s);
    return new Metadata(
        jdbc.query(
            "SELECT id,nombre FROM categorias_gasto ORDER BY nombre,id",
            (r, n) -> new Category(r.getLong(1), r.getString(2))),
        s.has("AUTORIZAR_RETIRO"));
  }

  public Page list(CurrentAccess.Scope s, String from, String to, int page) {
    allowed(s);
    var p = ReportPeriod.parse(from, to);
    if (page < 0 || page > 100000) throw BusinessException.invalid("Revisa la página solicitada.");
    var args =
        new Object[] {s.branchId(), java.sql.Date.valueOf(p.from()), java.sql.Date.valueOf(p.to())};
    long total =
        jdbc.queryForObject(
            "SELECT count(*) FROM gastos_operativos WHERE sucursal_id=? AND fecha_devengo BETWEEN ? AND ?",
            Long.class,
            args);
    return new Page(
        jdbc.query(
            SELECT
                + " AND g.fecha_devengo BETWEEN ? AND ? ORDER BY g.fecha_devengo DESC,g.id DESC LIMIT 24 OFFSET ?",
            this::map,
            s.branchId(),
            java.sql.Date.valueOf(p.from()),
            java.sql.Date.valueOf(p.to()),
            (long) page * 24),
        page,
        24,
        total);
  }

  public Expense operation(CurrentAccess.Scope s, String operation) {
    allowed(s);
    var key = key(operation);
    var rows =
        jdbc.query(
            SELECT + " AND g.clave_operacion=? AND g.usuario_id=?",
            this::map,
            s.branchId(),
            key,
            s.userId());
    if (rows.isEmpty()) throw BusinessException.missing();
    return rows.getFirst();
  }

  private static UUID key(String value) {
    try {
      var key = UUID.fromString(value);
      if (key.version() != 4 || !key.toString().equals(value)) throw new IllegalArgumentException();
      return key;
    } catch (Exception ex) {
      throw BusinessException.invalid("Actualiza el formulario para identificar el gasto.");
    }
  }

  @Transactional
  public Expense create(CurrentAccess.Scope s, Input input) {
    allowed(s);
    access.require(s.userId(), s.branchId(), "AUTORIZAR_RETIRO");
    if (input == null) throw BusinessException.invalid("Completa el gasto antes de guardar.");
    UUID key = key(input.operationId());
    long category = Values.id(input.categoryId());
    var period = ReportPeriod.parse(input.date(), input.date());
    if (period.from().isAfter(LocalDate.now(ReportPeriod.ZONE)))
      throw BusinessException.invalid("El gasto no puede tener fecha futura.");
    String concept = Values.text(input.concept(), 500, "Concepto"),
        receipt = Values.optional(input.receipt(), 250);
    var amount = Values.decimal(input.amount(), 12, 2, true, "Importe del gasto");
    String mode = input.disbursement();
    if (mode == null || !Set.of("CAJA", "BANCO", "PENDIENTE").contains(mode))
      throw BusinessException.invalid("Selecciona cómo se pagó el gasto.");
    jdbc.queryForObject(
        "SELECT pg_advisory_xact_lock(hashtextextended(?::text,107))",
        Object.class,
        key.toString());
    var old =
        jdbc.queryForList(
            "SELECT id,sucursal_id,usuario_id,categoria_id,fecha_devengo,concepto,monto,medio_desembolso,comprobante FROM gastos_operativos WHERE clave_operacion=?",
            key);
    if (!old.isEmpty()) {
      var r = old.getFirst();
      if (((Number) r.get("sucursal_id")).longValue() != s.branchId()
          || ((Number) r.get("usuario_id")).longValue() != s.userId()
          || ((Number) r.get("categoria_id")).longValue() != category
          || !r.get("fecha_devengo").toString().equals(input.date())
          || !concept.equals(r.get("concepto"))
          || amount.compareTo((BigDecimal) r.get("monto")) != 0
          || !mode.equals(r.get("medio_desembolso"))
          || !Objects.equals(receipt, r.get("comprobante"))) throw BusinessException.conflict();
      return operation(s, key.toString());
    }
    if (!Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS(SELECT 1 FROM categorias_gasto WHERE id=?)", Boolean.class, category)))
      throw BusinessException.invalid("Selecciona una categoría de gasto.");
    CounterCash.Turn turn = null;
    if (mode.equals("CAJA")) {
      turn = cash.current(s.branchId());
      if (turn == null)
        throw new BusinessException(
            BusinessException.Kind.CONFLICT,
            "Abre primero la caja del mostrador para registrar un gasto pagado desde ella.");
      cash.lockOpen(s.branchId(), turn.id());
    }
    jdbc.queryForObject(
        "SELECT set_config('spiedo.usuario_id',?,true)", String.class, Long.toString(s.userId()));
    try {
      long id =
          jdbc.queryForObject(
              "INSERT INTO gastos_operativos(sucursal_id,categoria_id,usuario_id,usuario_autorizo_id,fecha_devengo,concepto,monto,comprobante,medio_desembolso,clave_operacion) VALUES(?,?,?,?,?,?,?,?,?,?) RETURNING id",
              Long.class,
              s.branchId(),
              category,
              s.userId(),
              s.userId(),
              java.sql.Date.valueOf(period.from()),
              concept,
              amount,
              receipt,
              mode,
              key);
      if (turn != null)
        jdbc.update(
            "INSERT INTO movimientos_caja(turno_caja_id,sucursal_id,usuario_id,usuario_autorizo_id,tipo,monto,concepto,comprobante_adjunto,gasto_id,clave_idempotencia) VALUES(?,?,?,?,'EGRESO_GASTO_MENOR',?,?,?,?,?)",
            turn.id(),
            s.branchId(),
            s.userId(),
            s.userId(),
            amount,
            concept,
            receipt,
            id,
            key);
      return operation(s, key.toString());
    } catch (DataAccessException ex) {
      for (Throwable t = ex; t != null; t = t.getCause())
        if (t instanceof SQLException error
            && Set.of("P0001", "40001", "40P01", "23514").contains(error.getSQLState()))
          throw new BusinessException(
              BusinessException.Kind.CONFLICT,
              "No se registró el gasto. Revisa que la caja siga abierta y tenga efectivo suficiente; después vuelve a intentar con esta misma identificación.");
      throw ex;
    }
  }
}
