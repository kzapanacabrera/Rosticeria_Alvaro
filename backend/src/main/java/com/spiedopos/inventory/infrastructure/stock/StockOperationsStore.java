package com.spiedopos.inventory.infrastructure.stock;

import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.platform.api.*;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class StockOperationsStore {
  public record Ingredient(long id, String name, String unit, BigDecimal available) {}

  public java.util.List<Ingredient> ingredients(CurrentAccess.Scope s, String query) {
    return ingredients(s, query, 0, 100);
  }

  public java.util.List<Ingredient> ingredients(
      CurrentAccess.Scope s, String query, int page, int size) {
    read(s);
    if (page < 0 || page > 100000 || size < 1 || size > 100)
      throw BusinessException.invalid("Revisa la página solicitada.");
    String q = Values.optional(query, 100);
    if (q == null) q = "";
    return j.query(
        "SELECT i.id,i.nombre,u.simbolo,coalesce(v.stock_actual,0) FROM insumos i JOIN unidades_medida u ON u.id=i.unidad_medida_id LEFT JOIN inventario_sucursal v ON v.insumo_id=i.id AND v.sucursal_id=? WHERE i.activo AND i.control_stock<>'SIN_CONTROL' AND strpos(lower(i.nombre),lower(?))>0 ORDER BY i.nombre,i.id LIMIT ? OFFSET ?",
        (r, n) -> new Ingredient(r.getLong(1), r.getString(2), r.getString(3), r.getBigDecimal(4)),
        s.branchId(),
        q,
        size,
        (long) page * size);
  }

  public record Input(
      String operationId,
      String action,
      String ingredientId,
      String quantity,
      String unitCost,
      String reason,
      String wasteTypeId,
      Boolean costKnown) {
    public Input(
        String operationId,
        String action,
        String ingredientId,
        String quantity,
        String unitCost,
        String reason,
        String wasteTypeId) {
      this(operationId, action, ingredientId, quantity, unitCost, reason, wasteTypeId, null);
    }
  }

  public record Option(long id, String name) {}

  public record Metadata(List<Option> wasteTypes, boolean canAdjust, boolean canWaste) {}

  private final JdbcTemplate j;
  private final CurrentAccess access;
  private final OperationJournal log;

  public StockOperationsStore(JdbcTemplate j, CurrentAccess access, OperationJournal log) {
    this.j = j;
    this.access = access;
    this.log = log;
  }

  private void read(CurrentAccess.Scope s) {
    if (!s.has("AJUSTAR_INVENTARIO") && !s.has("REGISTRAR_MERMA"))
      access.require(s.userId(), s.branchId(), "AJUSTAR_INVENTARIO");
  }

  public Metadata metadata(CurrentAccess.Scope s, long ingredient) {
    read(s);
    return new Metadata(
        j.query(
            "SELECT id,nombre FROM tipos_merma WHERE codigo<>'CANCELACION' ORDER BY nombre,id",
            (r, n) -> new Option(r.getLong(1), r.getString(2))),
        s.has("AJUSTAR_INVENTARIO"),
        s.has("REGISTRAR_MERMA"));
  }

  public OperationJournal.Result operation(CurrentAccess.Scope s, String key) {
    read(s);
    return log.find(s.branchId(), s.userId(), "INVENTARIO", key);
  }

  @Transactional
  public OperationJournal.Result act(CurrentAccess.Scope s, Input i) {
    if (i == null) throw BusinessException.invalid("Completa los datos.");
    String action = Objects.toString(i.action(), "");
    if (!Set.of("ADD", "REMOVE", "WASTE", "MINIMUM", "COUNT").contains(action))
      throw BusinessException.invalid("Elige el movimiento.");
    access.require(
        s.userId(),
        s.branchId(),
        action.equals("WASTE") ? "REGISTRAR_MERMA" : "AJUSTAR_INVENTARIO");
    UUID key = log.key(i.operationId());
    long ingredient = Values.id(i.ingredientId());
    var qty =
        Values.decimal(
            i.quantity(), 16, 6, !action.equals("MINIMUM") && !action.equals("COUNT"), "Cantidad");
    String reason = Values.text(i.reason(), 500, "Motivo");
    Long old = log.begin(s.branchId(), s.userId(), "INVENTARIO", key, i);
    if (old != null) return new OperationJournal.Result(key, "INVENTARIO", old);
    var ingredients =
        j.queryForList(
            "SELECT id FROM insumos WHERE id=? AND activo AND control_stock<>'SIN_CONTROL' FOR SHARE",
            ingredient);
    if (ingredients.isEmpty()) throw BusinessException.missing();
    log.actor(s.userId());
    j.update(
        "INSERT INTO inventario_sucursal(sucursal_id,insumo_id) VALUES(?,?) ON CONFLICT DO NOTHING",
        s.branchId(),
        ingredient);
    var stock =
        j.queryForMap(
            "SELECT stock_actual,costo_unitario_promedio FROM inventario_sucursal WHERE sucursal_id=? AND insumo_id=? FOR UPDATE",
            s.branchId(),
            ingredient);
    if (action.equals("COUNT")) {
      BigDecimal difference = qty.subtract((BigDecimal) stock.get("stock_actual"));
      if (difference.signum() != 0)
        j.update(
            "INSERT INTO movimientos_inventario(sucursal_id,insumo_id,usuario_id,tipo_movimiento,cantidad,costo_unitario_aplicado,motivo,clave_idempotencia,costo_confirmado) VALUES(?,?,?,?,?,?,?,?,?)",
            s.branchId(),
            ingredient,
            s.userId(),
            difference.signum() > 0 ? "AJUSTE_POSITIVO" : "AJUSTE_NEGATIVO",
            difference.abs(),
            stock.get("costo_unitario_promedio"),
            "Conteo físico: " + reason,
            key,
            false);
      return log.finish(s.branchId(), s.userId(), "INVENTARIO", key, i, ingredient);
    }
    long id = ingredient;
    if (action.equals("MINIMUM"))
      j.update(
          "UPDATE inventario_sucursal SET stock_minimo_alerta=? WHERE sucursal_id=? AND insumo_id=?",
          qty,
          s.branchId(),
          ingredient);
    else if (action.equals("WASTE")) {
      long type = Values.id(i.wasteTypeId());
      if (!Boolean.TRUE.equals(
          j.queryForObject(
              "SELECT EXISTS(SELECT 1 FROM tipos_merma WHERE id=? AND codigo<>'CANCELACION')",
              Boolean.class,
              type))) throw BusinessException.invalid("Elige el tipo de pérdida.");
      id =
          j.queryForObject(
              "INSERT INTO registro_mermas(sucursal_id,usuario_id,insumo_id,tipo_merma_id,tanda_spiedo_id,cantidad,costo_unitario,tratamiento_stock,observacion_motivo,clave_operacion) VALUES(?,?,?,?,?,?,0,'DESCONTAR',?,?) RETURNING id",
              Long.class,
              s.branchId(),
              s.userId(),
              ingredient,
              type,
              null,
              qty,
              reason,
              key);
    } else {
      BigDecimal cost =
          action.equals("ADD")
              ? Values.decimal(i.unitCost(), 16, 6, false, "Costo unitario")
              : (BigDecimal) stock.get("costo_unitario_promedio");
      if (action.equals("ADD") && Boolean.FALSE.equals(i.costKnown()) && cost.signum() != 0)
        throw BusinessException.invalid("Si desconoces el costo, deja el importe en cero.");
      id =
          j.queryForObject(
              "INSERT INTO movimientos_inventario(sucursal_id,insumo_id,usuario_id,tipo_movimiento,cantidad,costo_unitario_aplicado,motivo,clave_idempotencia,costo_confirmado) VALUES(?,?,?,?,?,?,?,?,?) RETURNING id",
              Long.class,
              s.branchId(),
              ingredient,
              s.userId(),
              action.equals("ADD") ? "AJUSTE_POSITIVO" : "AJUSTE_NEGATIVO",
              qty,
              cost,
              reason,
              key,
              action.equals("ADD") ? i.costKnown() : null);
    }
    return log.finish(s.branchId(), s.userId(), "INVENTARIO", key, i, id);
  }
}
