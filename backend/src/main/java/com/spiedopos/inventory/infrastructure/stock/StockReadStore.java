package com.spiedopos.inventory.infrastructure.stock;

import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.inventory.domain.stock.StockData.*;
import com.spiedopos.platform.api.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Proyección sin escrituras de saldos; costos restringidos por permiso. */
@Service
@Transactional(readOnly = true)
public class StockReadStore {
  private final JdbcTemplate jdbc;
  private final CurrentAccess access;

  public StockReadStore(JdbcTemplate jdbc, CurrentAccess access) {
    this.jdbc = jdbc;
    this.access = access;
  }

  public Page list(CurrentAccess.Scope scope, String query, boolean lowOnly, int page, int size) {
    access.require(scope.userId(), scope.branchId(), "AJUSTAR_INVENTARIO");
    if (page < 0 || page > 100000 || size < 1 || size > 50)
      throw BusinessException.invalid("Revisa la página solicitada.");
    String q = Values.optional(query, 100);
    q = q == null ? "" : q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    String like = "%" + q + "%";
    String from =
        """
        FROM insumos i JOIN categorias_insumo c ON c.id=i.categoria_id
        JOIN unidades_medida u ON u.id=i.unidad_medida_id
        LEFT JOIN inventario_sucursal inv ON inv.insumo_id=i.id AND inv.sucursal_id=?
        WHERE i.activo AND i.control_stock<>'SIN_CONTROL' AND (i.nombre ILIKE ? OR i.codigo ILIKE ?)
        AND (NOT ? OR coalesce(inv.stock_actual,0)<=coalesce(inv.stock_minimo_alerta,0))
        """;
    var items =
        jdbc.query(
            """
        SELECT i.id,i.control_stock,i.nombre,c.nombre categoria,u.simbolo,i.naturaleza,
        i.imagen_url,coalesce(inv.stock_actual,0) disponible,coalesce(inv.stock_minimo_alerta,0) minimo,
        inv.insumo_id IS NOT NULL configurado,inv.updated_at,CASE WHEN coalesce(inv.costo_confirmado,inv.costo_unitario_promedio>0) THEN inv.costo_unitario_promedio END costo_promedio,
        coalesce(inv.costo_confirmado,inv.costo_unitario_promedio>0,false) costo_conocido,
        NOT EXISTS(SELECT 1 FROM movimientos_inventario mi WHERE mi.insumo_id=i.id AND mi.sucursal_id=?) puede_iniciar
        """
                + from
                + " ORDER BY i.nombre,i.id LIMIT ? OFFSET ?",
            (rs, n) ->
                new Item(
                    rs.getLong("id"),
                    rs.getString("nombre"),
                    rs.getString("categoria"),
                    rs.getString("simbolo"),
                    rs.getString("naturaleza"),
                    rs.getString("imagen_url"),
                    rs.getBigDecimal("disponible"),
                    rs.getBigDecimal("minimo"),
                    rs.getBoolean("configurado"),
                    rs.getTimestamp("updated_at") == null
                        ? null
                        : rs.getTimestamp("updated_at").toInstant(),
                    rs.getBoolean("puede_iniciar"),
                    scope.has("VER_COSTOS_REALES") ? rs.getBigDecimal("costo_promedio") : null,
                    scope.has("VER_COSTOS_REALES") ? rs.getBoolean("costo_conocido") : null,
                    rs.getString("control_stock")),
            scope.branchId(),
            scope.branchId(),
            like,
            like,
            lowOnly,
            size,
            (long) page * size);
    long total =
        jdbc.queryForObject(
            "SELECT count(*) " + from, Long.class, scope.branchId(), like, like, lowOnly);
    return new Page(items, page, size, total, access.canManageSharedCatalog(scope.userId()));
  }
}
