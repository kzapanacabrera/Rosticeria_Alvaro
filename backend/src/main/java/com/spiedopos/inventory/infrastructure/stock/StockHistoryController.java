package com.spiedopos.inventory.infrastructure.stock;

import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.platform.api.*;
import jakarta.servlet.http.HttpSession;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/stock/{branchId}/{ingredientId}/movements")
@Transactional(readOnly = true)
public class StockHistoryController {
  public record Movement(
      long id,
      String type,
      String direction,
      BigDecimal quantity,
      BigDecimal after,
      BigDecimal unitCost,
      String reason,
      Instant occurredAt) {}

  public record Page(
      String name, String unit, List<Movement> items, int page, int size, long total) {}

  private final CurrentAccess access;
  private final JdbcTemplate jdbc;

  public StockHistoryController(CurrentAccess access, JdbcTemplate jdbc) {
    this.access = access;
    this.jdbc = jdbc;
  }

  @GetMapping
  public Page list(
      @PathVariable String branchId,
      @PathVariable String ingredientId,
      @RequestParam(defaultValue = "0") int page,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session) {
    var s = access.selected(user, session);
    if (s.branchId() != Values.id(branchId))
      throw new BusinessException(
          BusinessException.Kind.FORBIDDEN, "La sucursal cambió. Vuelve a abrir inventario.");
    access.require(user, s.branchId(), "AJUSTAR_INVENTARIO");
    if (page < 0 || page > 100000) throw BusinessException.invalid("Revisa la página.");
    long ingredient = Values.id(ingredientId);
    var names =
        jdbc.queryForList(
            "SELECT i.nombre,u.simbolo FROM insumos i JOIN unidades_medida u ON u.id=i.unidad_medida_id WHERE i.id=?",
            ingredient);
    if (names.isEmpty()) throw BusinessException.missing();
    boolean costs = s.has("VER_COSTOS_REALES");
    var rows =
        jdbc.query(
            "SELECT id,tipo_movimiento,cantidad,stock_posterior,CASE WHEN coalesce(costo_confirmado,costo_unitario_aplicado>0) THEN costo_unitario_aplicado END costo_unitario_aplicado,motivo,created_at FROM movimientos_inventario WHERE sucursal_id=? AND insumo_id=? ORDER BY created_at DESC,id DESC LIMIT 30 OFFSET ?",
            (r, n) -> {
              String type = r.getString(2);
              return new Movement(
                  r.getLong(1),
                  type,
                  List.of("APERTURA", "COMPRA_PROVEEDOR", "SALIDA_PRODUCCION", "AJUSTE_POSITIVO")
                          .contains(type)
                      ? "ENTRADA"
                      : "SALIDA",
                  r.getBigDecimal(3),
                  r.getBigDecimal(4),
                  costs ? r.getBigDecimal(5) : null,
                  r.getString(6),
                  r.getTimestamp(7).toInstant());
            },
            s.branchId(),
            ingredient,
            (long) page * 30);
    return new Page(
        (String) names.getFirst().get("nombre"),
        (String) names.getFirst().get("simbolo"),
        rows,
        page,
        30,
        jdbc.queryForObject(
            "SELECT count(*) FROM movimientos_inventario WHERE sucursal_id=? AND insumo_id=?",
            Long.class,
            s.branchId(),
            ingredient));
  }
}
