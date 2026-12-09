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
public class AdministrativePaymentsStore {
  public record Input(
      String operationId,
      String kind,
      String targetId,
      String amount,
      String mode,
      String reference,
      String reason,
      String beneficiary,
      @com.fasterxml.jackson.annotation.JsonInclude(
              com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
          String receiptId) {
    public Input(
        String operationId,
        String kind,
        String targetId,
        String amount,
        String mode,
        String reference,
        String reason,
        String beneficiary) {
      this(operationId, kind, targetId, amount, mode, reference, reason, beneficiary, null);
    }
  }

  public record Payable(
      String kind,
      long id,
      String name,
      String date,
      BigDecimal total,
      BigDecimal paid,
      BigDecimal pending) {}

  public record Page(List<Payable> items, int page, int size, long total) {}

  public record Movement(
      long id,
      String type,
      BigDecimal amount,
      String concept,
      String beneficiary,
      String date,
      String origin,
      UUID receiptId,
      boolean awaitingOpening) {}

  public record History(List<Movement> items, int page, int size, long total) {}

  public record Summary(
      BigDecimal purchasePaid,
      BigDecimal expensePaid,
      BigDecimal withdrawals,
      BigDecimal advances,
      BigDecimal extraIncome,
      BigDecimal purchasesWithoutPayments,
      BigDecimal pendingExpenses) {}

  private final JdbcTemplate j;
  private final CurrentAccess access;
  private final CounterCash cash;
  private final OperationJournal log;
  private final CounterTreasury origins;
  private final PaymentReceipts receipts;

  public AdministrativePaymentsStore(
      JdbcTemplate j,
      CurrentAccess access,
      CounterCash cash,
      OperationJournal log,
      CounterTreasury origins,
      PaymentReceipts receipts) {
    this.j = j;
    this.access = access;
    this.cash = cash;
    this.log = log;
    this.origins = origins;
    this.receipts = receipts;
  }

  private void allowed(CurrentAccess.Scope s) {
    access.require(s.userId(), s.branchId(), "VER_COSTOS_REALES");
    access.require(s.userId(), s.branchId(), "VER_MARGENES_UTILIDAD");
  }

  private static final String PAYABLES =
      """
 WITH payable AS (
 SELECT 'PURCHASE' kind,c.id,'Compra #'||c.id name,c.fecha_documento date,v.total_vigente total,v.pagado paid
 FROM compras c JOIN v_saldos_compra v ON v.id=c.id
 WHERE c.sucursal_id=? AND c.estado='RECIBIDA'
 UNION ALL
 SELECT 'EXPENSE',g.id,g.concepto,g.fecha_devengo,g.monto,coalesce(a.paid,0)
 FROM gastos_operativos g LEFT JOIN LATERAL(SELECT sum(monto) paid FROM v_pagos_administrativos_vigentes WHERE gasto_id=g.id) a ON true
 WHERE g.sucursal_id=? AND g.medio_desembolso='PENDIENTE' AND NOT EXISTS(SELECT 1 FROM reversiones_gasto r WHERE r.gasto_id=g.id))
 """;

  private void page(int page) {
    if (page < 0 || page > 100000) throw BusinessException.invalid("Revisa la página.");
  }

  public Page payables(CurrentAccess.Scope s, int page) {
    allowed(s);
    page(page);
    return new Page(
        j.query(
            PAYABLES
                + " SELECT kind,id,name,date,total,paid,total-paid FROM payable WHERE total>paid ORDER BY date DESC,kind,id DESC LIMIT 24 OFFSET ?",
            (r, n) ->
                new Payable(
                    r.getString(1),
                    r.getLong(2),
                    r.getString(3),
                    r.getDate(4).toString(),
                    r.getBigDecimal(5),
                    r.getBigDecimal(6),
                    r.getBigDecimal(7)),
            s.branchId(),
            s.branchId(),
            (long) page * 24),
        page,
        24,
        j.queryForObject(
            PAYABLES + " SELECT count(*) FROM payable WHERE total>paid",
            Long.class,
            s.branchId(),
            s.branchId()));
  }

  public History history(CurrentAccess.Scope s, String from, String to, int page) {
    allowed(s);
    page(page);
    var p = ReportPeriod.parse(from, to);
    var start = java.sql.Timestamp.from(p.start());
    var end = java.sql.Timestamp.from(p.end());
    String where = " WHERE x.sucursal_id=? AND x.created_at>=? AND x.created_at<?";
    String joins =
        " FROM movements x LEFT JOIN tesoreria_movimientos tm ON tm.clave=x.clave LEFT JOIN comprobantes_operacion cp ON cp.clave=x.clave";
    String history =
        """
      WITH movements AS (
       SELECT m.id,CASE
       WHEN EXISTS(SELECT 1 FROM reversiones_pago_administrativo r WHERE r.movimiento_caja_id=m.id) THEN 'REVERSION_PAGO_CAJA'
       WHEN EXISTS(SELECT 1 FROM reintegros_proveedor r WHERE r.movimiento_caja_id=m.id) THEN 'REINTEGRO_PROVEEDOR_CAJA'
       WHEN EXISTS(SELECT 1 FROM reversiones_gasto r WHERE r.movimiento_caja_id=m.id) THEN 'RECUPERACION_CAJA'
       ELSE m.tipo END tipo,m.monto,m.concepto,m.beneficiario,m.sucursal_id,m.created_at,m.clave_idempotencia clave FROM movimientos_caja m
       UNION ALL SELECT p.id,CASE WHEN p.compra_id IS NOT NULL THEN 'PAGO_PROVEEDOR_BANCO' ELSE 'GASTO_BANCO' END,p.monto,
        coalesce(o.contenido->>'reason','Pago registrado')||' · Ref. '||p.referencia,NULL,p.sucursal_id,p.created_at,p.clave
       FROM pagos_administrativos p LEFT JOIN operaciones_administrativas o ON o.clave=p.clave WHERE p.medio='BANCO'
       UNION ALL SELECT id,'RECUPERACION_BANCO',monto_recuperado,motivo||' · Ref. '||referencia,NULL,sucursal_id,created_at,clave FROM reversiones_gasto WHERE medio='BANCO'
       UNION ALL SELECT id,'REVERSION_PAGO_'||medio,monto,motivo||' · Ref. '||coalesce(referencia,''),NULL,sucursal_id,created_at,clave FROM reversiones_pago_administrativo WHERE medio<>'CAJA'
       UNION ALL SELECT id,'REINTEGRO_PROVEEDOR_'||medio,monto,motivo||' · Ref. '||coalesce(referencia,''),NULL,sucursal_id,created_at,clave FROM reintegros_proveedor WHERE medio<>'CAJA')
      """;
    return new History(
        j.query(
            history
                + "SELECT x.id,x.tipo,x.monto,x.concepto,x.beneficiario,x.created_at::text,tm.origen,cp.comprobante_id,(tm.origen IN ('CASH_BOX','BANK_BOX') AND tm.turno_caja_id IS NULL) pendiente"
                + joins
                + where
                + " ORDER BY x.created_at DESC,x.tipo,x.id DESC LIMIT 24 OFFSET ?",
            (r, n) ->
                new Movement(
                    r.getLong(1),
                    r.getString(2),
                    r.getBigDecimal(3),
                    r.getString(4),
                    r.getString(5),
                    r.getString(6),
                    r.getString(7),
                    r.getObject(8, UUID.class),
                    r.getBoolean(9)),
            s.branchId(),
            start,
            end,
            (long) page * 24),
        page,
        24,
        j.queryForObject(
            history + "SELECT count(*)" + joins + where, Long.class, s.branchId(), start, end));
  }

  public Summary summary(CurrentAccess.Scope s, String from, String to) {
    allowed(s);
    var p = ReportPeriod.parse(from, to);
    var start = java.sql.Timestamp.from(p.start());
    var end = java.sql.Timestamp.from(p.end());
    BigDecimal supplier =
        j.queryForObject(
            "SELECT coalesce(sum(monto),0) FROM (SELECT monto,sucursal_id,created_at FROM pagos_administrativos WHERE compra_id IS NOT NULL UNION ALL SELECT -r.monto,r.sucursal_id,r.created_at FROM reversiones_pago_administrativo r JOIN pagos_administrativos p ON p.id=r.pago_id WHERE p.compra_id IS NOT NULL UNION ALL SELECT -monto,sucursal_id,created_at FROM reintegros_proveedor) x WHERE sucursal_id=? AND created_at>=? AND created_at<?",
            BigDecimal.class,
            s.branchId(),
            start,
            end);
    BigDecimal expense =
        j.queryForObject(
            "SELECT coalesce(sum(monto),0) FROM (SELECT monto,sucursal_id,created_at FROM pagos_administrativos WHERE gasto_id IS NOT NULL UNION ALL SELECT -r.monto,r.sucursal_id,r.created_at FROM reversiones_pago_administrativo r JOIN pagos_administrativos p ON p.id=r.pago_id WHERE p.gasto_id IS NOT NULL UNION ALL SELECT -r.monto_recuperado,r.sucursal_id,r.created_at FROM reversiones_gasto r JOIN gastos_operativos g ON g.id=r.gasto_id WHERE g.medio_desembolso='PENDIENTE') x WHERE sucursal_id=? AND created_at>=? AND created_at<?",
            BigDecimal.class,
            s.branchId(),
            start,
            end);
    var sums =
        j.queryForMap(
            "SELECT coalesce(sum(monto) FILTER(WHERE tipo='RETIRO_PROPIETARIO'),0) withdrawals,coalesce(sum(monto) FILTER(WHERE tipo='EGRESO_ADELANTO'),0) advances,coalesce(sum(monto) FILTER(WHERE tipo='INGRESO_EXTRA' AND NOT EXISTS(SELECT 1 FROM reversiones_pago_administrativo r WHERE r.movimiento_caja_id=m.id) AND NOT EXISTS(SELECT 1 FROM reintegros_proveedor r WHERE r.movimiento_caja_id=m.id) AND NOT EXISTS(SELECT 1 FROM reversiones_gasto r WHERE r.movimiento_caja_id=m.id)),0) extra FROM movimientos_caja m WHERE sucursal_id=? AND created_at>=? AND created_at<?",
            s.branchId(),
            start,
            end);
    var pending =
        j.queryForMap(
            PAYABLES
                + " SELECT coalesce(sum(greatest(total-paid,0)) FILTER(WHERE kind='PURCHASE'),0) purchases,coalesce(sum(greatest(total-paid,0)) FILTER(WHERE kind='EXPENSE'),0) expenses FROM payable",
            s.branchId(),
            s.branchId());
    return new Summary(
        supplier,
        expense,
        (BigDecimal) sums.get("withdrawals"),
        (BigDecimal) sums.get("advances"),
        (BigDecimal) sums.get("extra"),
        (BigDecimal) pending.get("purchases"),
        (BigDecimal) pending.get("expenses"));
  }

  public OperationJournal.Result operation(CurrentAccess.Scope s, String key) {
    allowed(s);
    return log.find(s.branchId(), s.userId(), "TESORERIA", key);
  }

  @Transactional
  public OperationJournal.Result act(CurrentAccess.Scope s, Input i) {
    allowed(s);
    access.require(s.userId(), s.branchId(), "AUTORIZAR_RETIRO");
    if (i == null) throw BusinessException.invalid("Completa el movimiento.");
    String kind = Objects.toString(i.kind(), "");
    if (!Set.of("PURCHASE", "EXPENSE", "WITHDRAWAL", "ADVANCE", "EXTRA").contains(kind))
      throw BusinessException.invalid("Elige el movimiento.");
    boolean payment = kind.equals("PURCHASE") || kind.equals("EXPENSE");
    if (!CounterTreasury.valid(i.mode())
            && !Set.of("CAJA", "BANCO").contains(Objects.toString(i.mode(), ""))
        || (!payment && !i.mode().equals("CAJA")))
      throw BusinessException.invalid("Selecciona el medio.");
    var amount = Values.decimal(i.amount(), 12, 2, true, "Importe");
    var reason = Values.text(i.reason(), 500, "Concepto");
    var reference = Values.optional(i.reference(), 250);
    var beneficiary = Values.optional(i.beneficiary(), 150);
    if ((i.mode().equals("BANCO") || i.mode().startsWith("BANK_"))
        && reference == null
        && i.receiptId() == null)
      throw BusinessException.invalid("Anota la referencia del pago ya realizado.");
    if ((kind.equals("ADVANCE") || kind.equals("WITHDRAWAL")) && beneficiary == null)
      throw BusinessException.invalid("Anota quién recibe el dinero.");
    if (reference == null && i.mode().startsWith("CASH_")) reference = "Efectivo";
    if (reference == null && i.receiptId() != null) reference = "Comprobante adjunto";
    UUID key = log.key(i.operationId());
    Long old = log.begin(s.branchId(), s.userId(), "TESORERIA", key, i);
    if (old != null) return new OperationJournal.Result(key, "TESORERIA", old);
    CounterCash.Turn turn = null;
    if (CounterTreasury.box(i.mode())) origins.lockDay(s.branchId());
    if (i.mode().equals("CAJA") || CounterTreasury.box(i.mode())) {
      turn = cash.current(s.branchId());
      if (turn == null && i.mode().equals("CAJA"))
        throw BusinessException.invalid("Abre primero la caja del mostrador.");
      if (turn != null) cash.lockOpen(s.branchId(), turn.id());
    }
    Long target = payment ? Values.id(i.targetId()) : null;
    if (payment) {
      String table = kind.equals("PURCHASE") ? "compras" : "gastos_operativos";
      if (j.queryForList(
              "SELECT id FROM " + table + " WHERE id=? AND sucursal_id=? FOR UPDATE",
              target,
              s.branchId())
          .isEmpty()) throw BusinessException.missing();
    }
    log.actor(s.userId());
    Long movement = null;
    if (turn != null && !CounterTreasury.valid(i.mode())) {
      String type =
          switch (kind) {
            case "PURCHASE" -> "PAGO_PROVEEDOR";
            case "EXPENSE" -> "EGRESO_GASTO_MENOR";
            case "WITHDRAWAL" -> "RETIRO_PROPIETARIO";
            case "ADVANCE" -> "EGRESO_ADELANTO";
            default -> "INGRESO_EXTRA";
          };
      movement =
          j.queryForObject(
              "INSERT INTO movimientos_caja(turno_caja_id,sucursal_id,usuario_id,usuario_autorizo_id,tipo,monto,concepto,beneficiario,comprobante_adjunto,clave_idempotencia) VALUES(?,?,?,?,?,?,?,?,?,?) RETURNING id",
              Long.class,
              turn.id(),
              s.branchId(),
              s.userId(),
              s.userId(),
              type,
              amount,
              reason,
              beneficiary,
              reference,
              key);
    }
    long id =
        payment
            ? j.queryForObject(
                "INSERT INTO pagos_administrativos(sucursal_id,usuario_id,compra_id,gasto_id,medio,monto,referencia,movimiento_caja_id,clave) VALUES(?,?,?,?,?,?,?,?,?) RETURNING id",
                Long.class,
                s.branchId(),
                s.userId(),
                kind.equals("PURCHASE") ? target : null,
                kind.equals("EXPENSE") ? target : null,
                CounterTreasury.valid(i.mode()) ? "BANCO" : i.mode(),
                amount,
                reference,
                movement,
                key)
            : Objects.requireNonNull(movement);
    if (CounterTreasury.valid(i.mode()))
      origins.record(
          s.branchId(),
          s.userId(),
          i.mode(),
          amount,
          key,
          turn == null ? null : turn.id(),
          id,
          null,
          null);
    var result = log.finish(s.branchId(), s.userId(), "TESORERIA", key, i, id);
    receipts.bind(s, i.receiptId(), key);
    return result;
  }
}
