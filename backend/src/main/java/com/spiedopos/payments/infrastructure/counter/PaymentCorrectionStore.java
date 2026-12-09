package com.spiedopos.payments.infrastructure.counter;

import com.spiedopos.cash.api.CounterCash;
import com.spiedopos.cash.api.CounterTreasury;
import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.platform.api.*;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class PaymentCorrectionStore {
  public record Payment(
      long id,
      String kind,
      long targetId,
      String name,
      BigDecimal amount,
      String mode,
      String reference,
      String date,
      boolean reversed,
      String origin) {}

  public record Credit(long id, String purchaseLabel, BigDecimal credit) {}

  public record Recovery(
      long id,
      String kind,
      long targetId,
      BigDecimal amount,
      String mode,
      String reason,
      String reference,
      String date) {}

  public record Input(
      String operationId,
      String kind,
      String targetId,
      String amount,
      String mode,
      String reason,
      String reference,
      @com.fasterxml.jackson.annotation.JsonInclude(
              com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
          String receiptId) {
    public Input(
        String operationId,
        String kind,
        String targetId,
        String amount,
        String mode,
        String reason,
        String reference) {
      this(operationId, kind, targetId, amount, mode, reason, reference, null);
    }
  }

  private final JdbcTemplate j;
  private final CurrentAccess access;
  private final OperationJournal log;
  private final CounterCash cash;
  private final CounterTreasury origins;
  private final PaymentReceipts receipts;

  public PaymentCorrectionStore(
      JdbcTemplate j,
      CurrentAccess access,
      OperationJournal log,
      CounterCash cash,
      CounterTreasury origins,
      PaymentReceipts receipts) {
    this.j = j;
    this.access = access;
    this.log = log;
    this.cash = cash;
    this.origins = origins;
    this.receipts = receipts;
  }

  private void allowed(CurrentAccess.Scope s) {
    access.require(s.userId(), s.branchId(), "VER_COSTOS_REALES");
    access.require(s.userId(), s.branchId(), "VER_MARGENES_UTILIDAD");
  }

  public List<Payment> payments(CurrentAccess.Scope s, String from, String to, int page) {
    allowed(s);
    var p = ReportPeriod.parse(from, to);
    if (page < 0 || page > 100000) throw BusinessException.invalid("Revisa la página.");
    return j.query(
        """
      SELECT p.*,(SELECT tm.origen FROM tesoreria_movimientos tm WHERE tm.pago_id=p.id) origin,CASE WHEN p.compra_id IS NOT NULL THEN 'PURCHASE' ELSE 'EXPENSE' END kind,
      coalesce(p.compra_id,p.gasto_id) target,CASE WHEN c.id IS NOT NULL THEN 'Compra #'||c.id ELSE g.concepto END name,
      EXISTS(SELECT 1 FROM reversiones_pago_administrativo r WHERE r.pago_id=p.id) reversed
      FROM pagos_administrativos p LEFT JOIN compras c ON c.id=p.compra_id LEFT JOIN gastos_operativos g ON g.id=p.gasto_id
      WHERE p.sucursal_id=? AND p.created_at>=? AND p.created_at<? ORDER BY p.id DESC LIMIT 24 OFFSET ?
      """,
        (r, n) ->
            new Payment(
                r.getLong("id"),
                r.getString("kind"),
                r.getLong("target"),
                r.getString("name"),
                r.getBigDecimal("monto"),
                r.getString("medio"),
                r.getString("referencia"),
                r.getTimestamp("created_at").toInstant().toString(),
                r.getBoolean("reversed"),
                r.getString("origin")),
        s.branchId(),
        java.sql.Timestamp.from(p.start()),
        java.sql.Timestamp.from(p.end()),
        (long) page * 24);
  }

  public List<Credit> credits(CurrentAccess.Scope s) {
    allowed(s);
    return j.query(
        "SELECT c.id,'Compra #'||c.id,v.credito FROM compras c JOIN v_saldos_compra v ON v.id=c.id WHERE c.sucursal_id=? AND v.credito>0 ORDER BY c.id DESC LIMIT 200",
        (r, n) -> new Credit(r.getLong(1), r.getString(2), r.getBigDecimal(3)),
        s.branchId());
  }

  public List<Recovery> recoveries(CurrentAccess.Scope s, String from, String to, int page) {
    allowed(s);
    var p = ReportPeriod.parse(from, to);
    if (page < 0 || page > 100000) throw BusinessException.invalid("Revisa la página.");
    return j.query(
        """
      SELECT x.*,coalesce((SELECT tm.origen FROM tesoreria_movimientos tm WHERE tm.clave=x.clave),x.medio) display_mode FROM (SELECT id,'REVERSE' kind,pago_id target_id,monto,medio,motivo,referencia,created_at,sucursal_id,clave FROM reversiones_pago_administrativo
      UNION ALL SELECT id,'REFUND',compra_id,monto,medio,motivo,referencia,created_at,sucursal_id,clave FROM reintegros_proveedor) x
      WHERE sucursal_id=? AND created_at>=? AND created_at<? ORDER BY created_at DESC,kind,id DESC LIMIT 24 OFFSET ?
      """,
        (r, n) ->
            new Recovery(
                r.getLong("id"),
                r.getString("kind"),
                r.getLong("target_id"),
                r.getBigDecimal("monto"),
                r.getString("display_mode"),
                r.getString("motivo"),
                r.getString("referencia"),
                r.getTimestamp("created_at").toInstant().toString()),
        s.branchId(),
        java.sql.Timestamp.from(p.start()),
        java.sql.Timestamp.from(p.end()),
        (long) page * 24);
  }

  public OperationJournal.Result operation(CurrentAccess.Scope s, String key) {
    allowed(s);
    return log.find(s.branchId(), s.userId(), "PAGO_CORREGIR", key);
  }

  @Transactional
  public OperationJournal.Result act(CurrentAccess.Scope s, Input i) {
    allowed(s);
    access.require(s.userId(), s.branchId(), "AUTORIZAR_RETIRO");
    if (i == null || !Set.of("REVERSE", "REFUND").contains(Objects.toString(i.kind(), "")))
      throw BusinessException.invalid("Elige qué vas a corregir.");
    if (!CounterTreasury.valid(i.mode())
        && !Set.of("CAJA", "BANCO", "REGISTRO").contains(Objects.toString(i.mode(), "")))
      throw BusinessException.invalid("Elige dónde se refleja el dinero.");
    String reason = Values.text(i.reason(), 500, "Motivo"),
        reference = Values.optional(i.reference(), 250);
    if (!i.mode().equals("CAJA")
        && !i.mode().startsWith("CASH_")
        && reference == null
        && i.receiptId() == null)
      throw BusinessException.invalid(
          "Anota una referencia que respalde esta recuperación o corrección.");
    if (reference == null && i.mode().startsWith("CASH_")) reference = "Efectivo";
    if (reference == null && i.receiptId() != null) reference = "Comprobante adjunto";
    var key = log.key(i.operationId());
    long target = Values.id(i.targetId());
    Long old = log.begin(s.branchId(), s.userId(), "PAGO_CORREGIR", key, i);
    if (old != null) return new OperationJournal.Result(key, "PAGO_CORREGIR", old);
    CounterCash.Turn turn = null;
    if (CounterTreasury.box(i.mode())) origins.lockDay(s.branchId());
    if (i.mode().equals("CAJA") || CounterTreasury.box(i.mode())) {
      turn = cash.current(s.branchId());
      if (turn == null && i.mode().equals("CAJA"))
        throw BusinessException.invalid("Abre la caja para registrar el efectivo que entra ahora.");
      if (turn != null) cash.lockOpen(s.branchId(), turn.id());
    }
    boolean reverse = i.kind().equals("REVERSE");
    BigDecimal amount;
    if (reverse) {
      var rows =
          j.queryForList(
              "SELECT p.* FROM pagos_administrativos p WHERE p.id=? AND p.sucursal_id=?",
              target,
              s.branchId());
      if (rows.isEmpty()) throw BusinessException.missing();
      var p = rows.getFirst();
      String table = p.get("compra_id") != null ? "compras" : "gastos_operativos";
      Object doc = p.get("compra_id") != null ? p.get("compra_id") : p.get("gasto_id");
      j.queryForList(
          "SELECT id FROM " + table + " WHERE id=? AND sucursal_id=? FOR UPDATE",
          doc,
          s.branchId());
      if (Boolean.TRUE.equals(
          j.queryForObject(
              "SELECT EXISTS(SELECT 1 FROM reversiones_pago_administrativo WHERE pago_id=?)",
              Boolean.class,
              target))) throw BusinessException.invalid("Este pago ya fue anulado.");
      amount = (BigDecimal) p.get("monto");
    } else {
      if (j.queryForList(
              "SELECT id FROM compras WHERE id=? AND sucursal_id=? FOR UPDATE",
              target,
              s.branchId())
          .isEmpty()) throw BusinessException.missing();
      amount = Values.decimal(i.amount(), 12, 2, true, "Dinero recuperado de la compra");
    }
    log.actor(s.userId());
    Long movement = null;
    if (turn != null && !CounterTreasury.valid(i.mode()))
      movement =
          j.queryForObject(
              "INSERT INTO movimientos_caja(turno_caja_id,sucursal_id,usuario_id,usuario_autorizo_id,tipo,monto,concepto,comprobante_adjunto,clave_idempotencia) VALUES(?,?,?,?,'INGRESO_EXTRA',?,?,?,?) RETURNING id",
              Long.class,
              turn.id(),
              s.branchId(),
              s.userId(),
              s.userId(),
              amount,
              (reverse ? "Reversión de pago #" : "Reintegro de compra #") + target + ": " + reason,
              reference,
              key);
    String table = reverse ? "reversiones_pago_administrativo" : "reintegros_proveedor",
        column = reverse ? "pago_id" : "compra_id";
    long id =
        j.queryForObject(
            "INSERT INTO "
                + table
                + "("
                + column
                + ",sucursal_id,usuario_id,monto,medio,motivo,referencia,movimiento_caja_id,clave) VALUES(?,?,?,?,?,?,?,?,?) RETURNING id",
            Long.class,
            target,
            s.branchId(),
            s.userId(),
            amount,
            CounterTreasury.valid(i.mode()) ? "BANCO" : i.mode(),
            reason,
            reference,
            movement,
            key);
    if (CounterTreasury.valid(i.mode()))
      origins.record(
          s.branchId(),
          s.userId(),
          i.mode(),
          amount,
          key,
          turn == null ? null : turn.id(),
          null,
          reverse ? id : null,
          reverse ? null : id);
    var result = log.finish(s.branchId(), s.userId(), "PAGO_CORREGIR", key, i, id);
    receipts.bind(s, i.receiptId(), key);
    return result;
  }
}
