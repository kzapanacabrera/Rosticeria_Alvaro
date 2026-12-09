package com.spiedopos.sales.infrastructure.counter;

import com.spiedopos.cash.api.CounterCash;
import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.platform.api.*;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class SaleManagementStore {
  public record Sale(
      long id, String number, String state, String date, BigDecimal total, BigDecimal refunded) {}

  public record Page(List<Sale> items, int page, int size, long total) {}

  public record Payment(
      long id, String method, String group, BigDecimal paid, BigDecimal refunded) {}

  public record Line(String name, BigDecimal quantity) {}

  public record Refund(
      long id, BigDecimal amount, String method, String reason, String reference, String date) {}

  public record Detail(
      Sale sale,
      List<Payment> payments,
      List<Line> lines,
      List<Refund> refunds,
      boolean canCancel) {}

  public record Input(
      String operationId,
      String action,
      String paymentId,
      String amount,
      String reason,
      Map<String, String> references) {}

  private final JdbcTemplate j;
  private final CurrentAccess access;
  private final CounterCash cash;
  private final OperationJournal journal;

  public SaleManagementStore(
      JdbcTemplate j, CurrentAccess access, CounterCash cash, OperationJournal journal) {
    this.j = j;
    this.access = access;
    this.cash = cash;
    this.journal = journal;
  }

  private void allowed(CurrentAccess.Scope s) {
    access.require(s.userId(), s.branchId(), "AUTORIZAR_DEVOLUCION");
  }

  private static final String SELECT =
      """
    SELECT o.id,o.numero_comanda,o.estado_cuenta,o.created_at::text,v.total_cliente,
      (SELECT coalesce(sum(d.monto),0) FROM devoluciones_pago d JOIN orden_pagos p ON p.id=d.pago_id WHERE p.orden_id=o.id) refunded
    FROM ordenes o JOIN v_totales_orden v ON v.orden_id=o.id WHERE o.sucursal_id=?
    """;

  private Sale map(java.sql.ResultSet r, int n) throws java.sql.SQLException {
    return new Sale(
        r.getLong(1),
        r.getString(2),
        r.getString(3),
        r.getString(4),
        r.getBigDecimal(5),
        r.getBigDecimal(6));
  }

  public Page list(CurrentAccess.Scope s, String from, String to, int page) {
    allowed(s);
    var period = ReportPeriod.parse(from, to);
    if (page < 0 || page > 100000) throw BusinessException.invalid("Revisa la página.");
    return new Page(
        j.query(
            SELECT + " AND o.created_at>=? AND o.created_at<? ORDER BY o.id DESC LIMIT 24 OFFSET ?",
            this::map,
            s.branchId(),
            java.sql.Timestamp.from(period.start()),
            java.sql.Timestamp.from(period.end()),
            (long) page * 24),
        page,
        24,
        j.queryForObject(
            "SELECT count(*) FROM ordenes WHERE sucursal_id=? AND created_at>=? AND created_at<?",
            Long.class,
            s.branchId(),
            java.sql.Timestamp.from(period.start()),
            java.sql.Timestamp.from(period.end())));
  }

  public Detail detail(CurrentAccess.Scope s, long id) {
    allowed(s);
    var rows = j.query(SELECT + " AND o.id=?", this::map, s.branchId(), id);
    if (rows.isEmpty()) throw BusinessException.missing();
    return new Detail(
        rows.getFirst(),
        j.query(
            "SELECT p.id,f.nombre,p.tipo_agrupacion,p.monto_pagado,(SELECT coalesce(sum(monto),0) FROM devoluciones_pago WHERE pago_id=p.id) FROM orden_pagos p JOIN formas_pago f ON f.id=p.forma_pago_id WHERE p.orden_id=? AND p.sucursal_id=? ORDER BY p.id",
            (r, n) ->
                new Payment(
                    r.getLong(1),
                    r.getString(2),
                    r.getString(3),
                    r.getBigDecimal(4),
                    r.getBigDecimal(5)),
            id,
            s.branchId()),
        j.query(
            "SELECT producto_nombre_aplicado,cantidad FROM orden_detalles WHERE orden_id=? AND sucursal_id=? ORDER BY id",
            (r, n) -> new Line(r.getString(1), r.getBigDecimal(2)),
            id,
            s.branchId()),
        j.query(
            "SELECT d.id,d.monto,f.nombre,d.motivo,d.referencia_transaccion,d.created_at::text FROM devoluciones_pago d JOIN formas_pago f ON f.id=d.forma_pago_id JOIN orden_pagos p ON p.id=d.pago_id WHERE p.orden_id=? AND p.sucursal_id=? ORDER BY d.id DESC",
            (r, n) ->
                new Refund(
                    r.getLong(1),
                    r.getBigDecimal(2),
                    r.getString(3),
                    r.getString(4),
                    r.getString(5),
                    r.getString(6)),
            id,
            s.branchId()),
        s.has("CANCELAR_ORDEN") && s.has("REGISTRAR_MERMA"));
  }

  public OperationJournal.Result operation(CurrentAccess.Scope s, String key) {
    allowed(s);
    return journal.find(s.branchId(), s.userId(), "VENTA", key);
  }

  @Transactional
  public OperationJournal.Result act(CurrentAccess.Scope s, long id, Input input) {
    allowed(s);
    if (input == null) throw BusinessException.invalid("Completa los datos.");
    UUID key = journal.key(input.operationId());
    String reason = Values.text(input.reason(), 500, "Motivo");
    if (!Set.of("REFUND", "CANCEL").contains(Objects.toString(input.action(), "")))
      throw BusinessException.invalid("Selecciona la operación.");
    var old =
        journal.begin(s.branchId(), s.userId(), "VENTA", key, Map.of("order", id, "input", input));
    if (old != null) return new OperationJournal.Result(key, "VENTA", old);
    if (input.action().equals("CANCEL")) {
      access.require(s.userId(), s.branchId(), "CANCELAR_ORDEN");
      access.require(s.userId(), s.branchId(), "REGISTRAR_MERMA");
    }
    var turn = cash.current(s.branchId());
    if (turn == null)
      throw BusinessException.invalid("Abre la caja antes de registrar una devolución.");
    cash.lockOpen(s.branchId(), turn.id());
    var orders =
        j.queryForList(
            "SELECT estado_cuenta FROM ordenes WHERE id=? AND sucursal_id=? FOR UPDATE",
            id,
            s.branchId());
    if (orders.isEmpty()) throw BusinessException.missing();
    if (orders.getFirst().get("estado_cuenta").equals("CANCELADA"))
      throw BusinessException.invalid("Esta venta ya está anulada.");
    journal.actor(s.userId());
    var payments =
        j.queryForList(
            "SELECT p.*,(SELECT coalesce(sum(monto),0) FROM devoluciones_pago WHERE pago_id=p.id) devuelto FROM orden_pagos p WHERE orden_id=? AND sucursal_id=? ORDER BY p.id",
            id,
            s.branchId());
    long selected = input.action().equals("REFUND") ? Values.id(input.paymentId()) : 0;
    boolean found = false;
    for (var p : payments) {
      long payment = ((Number) p.get("id")).longValue();
      if (selected != 0 && selected != payment) continue;
      found = true;
      BigDecimal remaining =
          ((BigDecimal) p.get("monto_pagado")).subtract((BigDecimal) p.get("devuelto"));
      BigDecimal amount =
          selected == 0
              ? remaining
              : Values.decimal(input.amount(), 12, 2, true, "Importe a devolver");
      if (amount.signum() == 0) continue;
      if (amount.compareTo(remaining) > 0)
        throw BusinessException.invalid("El importe supera lo que falta devolver en ese pago.");
      String reference =
          Values.optional(
              input.references() == null ? null : input.references().get(Long.toString(payment)),
              120);
      if (!p.get("tipo_agrupacion").equals("EFECTIVO") && reference == null)
        throw BusinessException.invalid(
            "Anota la referencia de la devolución digital ya realizada.");
      j.update(
          "INSERT INTO devoluciones_pago(pago_id,sucursal_id,turno_caja_id,usuario_id,usuario_autorizo_id,monto,forma_pago_id,tipo_agrupacion,motivo,referencia_transaccion,clave_idempotencia) VALUES(?,?,?,?,?,?,?,?,?,?,?)",
          payment,
          s.branchId(),
          turn.id(),
          s.userId(),
          s.userId(),
          amount,
          p.get("forma_pago_id"),
          p.get("tipo_agrupacion"),
          reason,
          reference,
          selected == 0 ? UUID.randomUUID() : key);
    }
    if (selected != 0 && !found) throw BusinessException.missing();
    if (input.action().equals("CANCEL"))
      j.queryForObject("SELECT fn_cancelar_orden(?,?,?)", Object.class, id, s.userId(), reason);
    return journal.finish(
        s.branchId(), s.userId(), "VENTA", key, Map.of("order", id, "input", input), id);
  }
}
