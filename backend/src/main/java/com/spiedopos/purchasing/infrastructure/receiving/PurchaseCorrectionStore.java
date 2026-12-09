package com.spiedopos.purchasing.infrastructure.receiving;

import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.platform.api.*;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class PurchaseCorrectionStore {
  public record Line(
      long id,
      String name,
      String unit,
      BigDecimal originalQuantity,
      BigDecimal remainingQuantity,
      BigDecimal available,
      BigDecimal originalTotal,
      BigDecimal currentTotal,
      BigDecimal referenceTotal,
      boolean addsInventory) {}

  public record Correction(
      long id,
      String kind,
      String name,
      BigDecimal quantity,
      BigDecimal invoiceChange,
      BigDecimal inventoryChange,
      BigDecimal resultChange,
      boolean costKnown,
      String reason,
      String reference,
      String date) {}

  public record Detail(
      long id,
      BigDecimal originalTotal,
      BigDecimal currentTotal,
      BigDecimal paid,
      BigDecimal pending,
      BigDecimal credit,
      List<Line> lines,
      List<Correction> history) {}

  public record Input(
      String operationId,
      String kind,
      String lineId,
      String quantity,
      String fullLineTotal,
      String remainingInStock,
      String reason,
      String reference) {}

  private final JdbcTemplate j;
  private final CurrentAccess access;
  private final OperationJournal log;

  public PurchaseCorrectionStore(JdbcTemplate j, CurrentAccess access, OperationJournal log) {
    this.j = j;
    this.access = access;
    this.log = log;
  }

  private void allowed(CurrentAccess.Scope s) {
    access.require(s.userId(), s.branchId(), "RECIBIR_COMPRA");
    access.require(s.userId(), s.branchId(), "VER_COSTOS_REALES");
  }

  public Detail detail(CurrentAccess.Scope s, long id) {
    allowed(s);
    var header =
        j.queryForList(
            "SELECT v.* FROM v_saldos_compra v JOIN compras c ON c.id=v.id WHERE v.id=? AND v.sucursal_id=? AND c.estado='RECIBIDA'",
            id,
            s.branchId());
    if (header.isEmpty()) throw BusinessException.missing();
    var h = header.getFirst();
    var lines =
        j.query(
            """
      SELECT d.*,cd.afecta_inventario,i.nombre,u.simbolo,coalesce(v.stock_actual,0) disponible FROM v_compra_lineas_saldo d JOIN compra_detalles cd ON cd.id=d.id
      JOIN insumos i ON i.id=d.insumo_id JOIN unidades_medida u ON u.id=i.unidad_medida_id
      LEFT JOIN inventario_sucursal v ON v.insumo_id=d.insumo_id AND v.sucursal_id=d.sucursal_id
      WHERE d.compra_id=? AND d.sucursal_id=? ORDER BY d.id
      """,
            (r, n) ->
                new Line(
                    r.getLong("id"),
                    r.getString("nombre"),
                    r.getString("simbolo"),
                    r.getBigDecimal("cantidad_base"),
                    r.getBigDecimal("cantidad_restante"),
                    r.getBigDecimal("disponible"),
                    r.getBigDecimal("total_linea"),
                    r.getBigDecimal("total_vigente"),
                    r.getBigDecimal("referencia_vigente"),
                    r.getBoolean("afecta_inventario")),
            id,
            s.branchId());
    var history =
        j.query(
            """
      SELECT c.*,i.nombre FROM v_correcciones_compra_costeadas c JOIN insumos i ON i.id=c.insumo_id
      WHERE compra_id=? AND sucursal_id=? ORDER BY id DESC LIMIT 200
      """,
            (r, n) ->
                new Correction(
                    r.getLong("id"),
                    r.getString("tipo"),
                    r.getString("nombre"),
                    r.getBigDecimal("cantidad"),
                    r.getBigDecimal("variacion_documento"),
                    r.getBigDecimal("variacion_inventario"),
                    r.getBoolean("conocido") ? r.getBigDecimal("impacto_efectivo") : null,
                    r.getBoolean("conocido"),
                    r.getString("motivo"),
                    r.getString("referencia"),
                    r.getTimestamp("created_at").toInstant().toString()),
            id,
            s.branchId());
    return new Detail(
        id,
        (BigDecimal) h.get("total_original"),
        (BigDecimal) h.get("total_vigente"),
        (BigDecimal) h.get("pagado"),
        (BigDecimal) h.get("pendiente"),
        (BigDecimal) h.get("credito"),
        lines,
        history);
  }

  public OperationJournal.Result operation(CurrentAccess.Scope s, String key) {
    allowed(s);
    return log.find(s.branchId(), s.userId(), "COMPRA_CORREGIR", key);
  }

  @Transactional
  public OperationJournal.Result correct(CurrentAccess.Scope s, long purchase, Input i) {
    allowed(s);
    access.require(s.userId(), s.branchId(), "AJUSTAR_INVENTARIO");
    if (i == null || !Set.of("DEVOLUCION", "PRECIO").contains(Objects.toString(i.kind(), "")))
      throw BusinessException.invalid("Elige la corrección.");
    String reason = Values.text(i.reason(), 500, "Motivo"),
        reference = Values.optional(i.reference(), 250);
    long line = Values.id(i.lineId());
    boolean returns = i.kind().equals("DEVOLUCION");
    BigDecimal quantity =
        returns
            ? Values.decimal(i.quantity(), 16, 6, true, "Cantidad que sale del inventario")
            : BigDecimal.ZERO;
    BigDecimal total =
        returns
            ? null
            : Values.decimal(
                i.fullLineTotal(), 12, 2, false, "Importe correcto de toda la línea original");
    BigDecimal stock =
        returns
            ? BigDecimal.ZERO
            : Values.decimal(
                i.remainingInStock(), 16, 6, false, "Unidades de esta compra que siguen en stock");
    var key = log.key(i.operationId());
    var content = Map.of("purchase", purchase, "input", i);
    Long old = log.begin(s.branchId(), s.userId(), "COMPRA_CORREGIR", key, content);
    if (old != null) return new OperationJournal.Result(key, "COMPRA_CORREGIR", old);
    if (j.queryForList(
            "SELECT id FROM compras WHERE id=? AND sucursal_id=? FOR UPDATE",
            purchase,
            s.branchId())
        .isEmpty()) throw BusinessException.missing();
    var items =
        j.queryForList(
            "SELECT insumo_id FROM compra_detalles WHERE id=? AND compra_id=? AND sucursal_id=?",
            line,
            purchase,
            s.branchId());
    if (items.isEmpty()) throw BusinessException.missing();
    log.actor(s.userId());
    long id =
        j.queryForObject(
            "INSERT INTO correcciones_compra(compra_id,sucursal_id,usuario_id,detalle_id,insumo_id,tipo,cantidad,importe_referencia,cantidad_en_stock,motivo,referencia,clave_operacion) VALUES(?,?,?,?,?,?,?,?,?,?,?,?) RETURNING id",
            Long.class,
            purchase,
            s.branchId(),
            s.userId(),
            line,
            items.getFirst().get("insumo_id"),
            i.kind(),
            quantity,
            total,
            stock,
            reason,
            reference,
            key);
    return log.finish(s.branchId(), s.userId(), "COMPRA_CORREGIR", key, content, id);
  }
}
