package com.spiedopos.inventory.infrastructure.stock;

import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.platform.api.*;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class CostConfirmationStore {
  public record Pending(
      String kind,
      long id,
      long ingredientId,
      String name,
      String unit,
      BigDecimal quantity,
      String date) {}

  public record Input(
      String operationId,
      String kind,
      String targetId,
      String ingredientId,
      String unitCost,
      String reason) {}

  private final JdbcTemplate j;
  private final CurrentAccess access;
  private final OperationJournal log;

  public CostConfirmationStore(JdbcTemplate j, CurrentAccess access, OperationJournal log) {
    this.j = j;
    this.access = access;
    this.log = log;
  }

  private void allowed(CurrentAccess.Scope s) {
    access.require(s.userId(), s.branchId(), "AJUSTAR_INVENTARIO");
    access.require(s.userId(), s.branchId(), "VER_COSTOS_REALES");
  }

  public List<Pending> pending(CurrentAccess.Scope s, String from, String to) {
    allowed(s);
    var p = ReportPeriod.parse(from, to);
    return j.query(
        """
      WITH pending AS (
       SELECT 'STOCK' kind,insumo_id id,insumo_id,stock_actual cantidad,updated_at fecha,sucursal_id
       FROM inventario_sucursal WHERE stock_actual>0 AND NOT coalesce(costo_confirmado,costo_unitario_promedio>0)
       UNION ALL SELECT 'VENTA',id,insumo_id,cantidad,created_at,sucursal_id FROM v_consumos_costeados WHERE NOT conocido
       UNION ALL SELECT 'MERMA',id,insumo_id,cantidad,created_at,sucursal_id FROM v_mermas_costeadas WHERE NOT conocido AND tratamiento_stock='DESCONTAR'
       UNION ALL SELECT 'AJUSTE',id,insumo_id,cantidad,created_at,sucursal_id FROM v_movimientos_costeados WHERE NOT conocido AND tipo_movimiento='AJUSTE_NEGATIVO'
       UNION ALL SELECT 'COMPRA',id,insumo_id,cantidad,created_at,sucursal_id FROM v_correcciones_compra_costeadas WHERE NOT conocido
       UNION ALL SELECT 'PRODUCCION',id,insumo_id,cantidad,created_at,sucursal_id FROM v_perdidas_produccion_costeadas WHERE NOT conocido
      ) SELECT p.kind,p.id,p.insumo_id,i.nombre,u.simbolo,p.cantidad,p.fecha FROM pending p
      JOIN insumos i ON i.id=p.insumo_id JOIN unidades_medida u ON u.id=i.unidad_medida_id
      WHERE p.sucursal_id=? AND (kind='STOCK' OR (fecha>=? AND fecha<?)) ORDER BY kind,fecha,id LIMIT 200
      """,
        (r, n) ->
            new Pending(
                r.getString(1),
                r.getLong(2),
                r.getLong(3),
                r.getString(4),
                r.getString(5),
                r.getBigDecimal(6),
                r.getTimestamp(7).toInstant().toString()),
        s.branchId(),
        java.sql.Timestamp.from(p.start()),
        java.sql.Timestamp.from(p.end()));
  }

  public OperationJournal.Result operation(CurrentAccess.Scope s, String key) {
    allowed(s);
    return log.find(s.branchId(), s.userId(), "COSTO", key);
  }

  @Transactional
  public OperationJournal.Result confirm(CurrentAccess.Scope s, Input i) {
    allowed(s);
    if (i == null) throw BusinessException.invalid("Completa el costo.");
    var cost = Values.decimal(i.unitCost(), 16, 6, false, "Costo unitario confirmado");
    var reason = Values.text(i.reason(), 500, "Referencia del costo");
    if (!java.util.Set.of("STOCK", "VENTA", "MERMA", "AJUSTE", "PRODUCCION", "COMPRA")
        .contains(java.util.Objects.toString(i.kind(), "")))
      throw BusinessException.invalid("Elige un costo pendiente.");
    var key = log.key(i.operationId());
    Long old = log.begin(s.branchId(), s.userId(), "COSTO", key, i);
    if (old != null) return new OperationJournal.Result(key, "COSTO", old);
    log.actor(s.userId());
    long id =
        j.queryForObject(
            "INSERT INTO confirmaciones_costo(sucursal_id,usuario_id,insumo_id,tipo,referencia_id,cantidad,costo_anterior,costo_unitario,motivo,clave_operacion) VALUES(?,?,?,?,?,1,0,?,?,?) RETURNING id",
            Long.class,
            s.branchId(),
            s.userId(),
            Values.id(i.ingredientId()),
            i.kind(),
            Values.id(i.targetId()),
            cost,
            reason,
            key);
    return log.finish(s.branchId(), s.userId(), "COSTO", key, i, id);
  }
}
