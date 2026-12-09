package com.spiedopos.inventory.infrastructure.stock;

import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.inventory.domain.stock.StockData.*;
import com.spiedopos.platform.api.*;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StockOpeningStore {
  private final JdbcTemplate jdbc;
  private final CurrentAccess access;

  public StockOpeningStore(JdbcTemplate jdbc, CurrentAccess access) {
    this.jdbc = jdbc;
    this.access = access;
  }

  @Transactional
  public Entry opening(CurrentAccess.Scope scope, Opening input) {
    access.require(scope.userId(), scope.branchId(), "AJUSTAR_INVENTARIO");
    long ingredient = Values.id(input.ingredientId());
    var qty = Values.decimal(input.quantity(), 16, 6, true, "Cantidad inicial");
    var cost = Values.decimal(input.unitCost(), 16, 6, false, "Costo por unidad");
    boolean known = input.costKnown() == null ? cost.signum() > 0 : input.costKnown();
    if (!known && cost.signum() != 0)
      throw BusinessException.invalid("Si desconoces el costo, deja el importe en cero.");
    String reason = Values.text(input.reason(), 500, "Motivo");
    UUID key;
    try {
      key = UUID.fromString(input.operationId());
      if (key.version() != 4) throw new IllegalArgumentException();
    } catch (Exception ex) {
      throw BusinessException.invalid("Actualiza la pantalla para identificar esta entrada.");
    }
    jdbc.queryForObject(
        "SELECT pg_advisory_xact_lock(hashtextextended(?::text,104))",
        Object.class,
        key.toString());
    var previous =
        jdbc.queryForList(
            "SELECT id,sucursal_id,insumo_id,cantidad,costo_unitario_aplicado,costo_confirmado,motivo,stock_posterior,usuario_id FROM movimientos_inventario WHERE clave_idempotencia=?",
            key);
    if (!previous.isEmpty()) {
      var row = previous.getFirst();
      if (((Number) row.get("sucursal_id")).longValue() != scope.branchId()
          || ((Number) row.get("usuario_id")).longValue() != scope.userId()
          || ((Number) row.get("insumo_id")).longValue() != ingredient
          || ((BigDecimal) row.get("cantidad")).compareTo(qty) != 0
          || ((BigDecimal) row.get("costo_unitario_aplicado")).compareTo(cost) != 0
          || (input.costKnown() != null
              && !Boolean.valueOf(known).equals(row.get("costo_confirmado")))
          || !reason.equals(row.get("motivo"))) throw BusinessException.conflict();
      return new Entry(
          ((Number) row.get("id")).longValue(), (BigDecimal) row.get("stock_posterior"));
    }
    boolean allowed =
        !jdbc.queryForList(
                "SELECT id FROM insumos WHERE id=? AND activo AND control_stock<>'SIN_CONTROL' FOR SHARE",
                Long.class,
                ingredient)
            .isEmpty();
    if (!allowed)
      throw BusinessException.invalid(
          "Selecciona un ingrediente activo para registrar las existencias iniciales.");
    jdbc.queryForObject(
        "SELECT set_config('spiedo.usuario_id',?,true)",
        String.class,
        Long.toString(scope.userId()));
    jdbc.update(
        "INSERT INTO inventario_sucursal(sucursal_id,insumo_id) VALUES(?,?) ON CONFLICT DO NOTHING",
        scope.branchId(),
        ingredient);
    jdbc.queryForObject(
        "SELECT stock_actual FROM inventario_sucursal WHERE sucursal_id=? AND insumo_id=? FOR UPDATE",
        BigDecimal.class,
        scope.branchId(),
        ingredient);
    if (Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS(SELECT 1 FROM movimientos_inventario WHERE sucursal_id=? AND insumo_id=?)",
            Boolean.class,
            scope.branchId(),
            ingredient)))
      throw new BusinessException(
          BusinessException.Kind.CONFLICT,
          "Este ingrediente ya tiene movimientos. La carga inicial no se puede repetir; las compras y correcciones se registran por separado.");
    return jdbc.query(
            "INSERT INTO movimientos_inventario(sucursal_id,insumo_id,usuario_id,tipo_movimiento,cantidad,costo_unitario_aplicado,motivo,clave_idempotencia,costo_confirmado) VALUES(?,?,?,'APERTURA',?,?,?,?,?) RETURNING id,stock_posterior",
            (rs, n) -> new Entry(rs.getLong(1), rs.getBigDecimal(2)),
            scope.branchId(),
            ingredient,
            scope.userId(),
            qty,
            cost,
            reason,
            key,
            known)
        .getFirst();
  }
}
