package com.spiedopos.printing.infrastructure.browser;

import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.platform.api.*;
import jakarta.servlet.http.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** Proyección del catálogo de mostrador para imprimir, sin costos ni existencias. */
@RestController
@RequestMapping("/api/v1/catalog/{branch}/printed-menu")
@Transactional(
    readOnly = true,
    isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
public class PrintedMenuController {
  public record Item(
      long id,
      String name,
      String description,
      String category,
      BigDecimal price,
      boolean variable,
      BigDecimal minimum,
      BigDecimal maximum) {}

  public record Menu(
      String businessName,
      String branchName,
      String address,
      String phone,
      Instant generatedAt,
      List<Item> items) {}

  private final CurrentAccess access;
  private final JdbcTemplate j;

  public PrintedMenuController(CurrentAccess access, JdbcTemplate j) {
    this.access = access;
    this.j = j;
  }

  @GetMapping
  public Menu get(
      @PathVariable String branch,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session,
      HttpServletResponse response) {
    response.setHeader("Cache-Control", "no-store");
    var s = access.selected(user, session);
    if (s.branchId() != Values.id(branch))
      throw new BusinessException(BusinessException.Kind.FORBIDDEN, "Vuelve a elegir el local.");
    access.require(user, s.branchId(), "GESTIONAR_PRECIOS");
    var items =
        j.query(
            "SELECT p.id,p.nombre,p.descripcion,c.nombre,ps.precio_venta,ps.precio_variable,ps.precio_minimo,ps.precio_maximo FROM productos p JOIN productos_sucursal ps ON ps.producto_id=p.id JOIN categorias_producto c ON c.id=p.categoria_id WHERE ps.sucursal_id=? AND ps.activo AND p.activo AND c.activo AND ps.precio_venta>0 ORDER BY c.orden_menu,c.id,p.nombre,p.id LIMIT 10001",
            (r, n) ->
                new Item(
                    r.getLong(1),
                    r.getString(2),
                    r.getString(3),
                    r.getString(4),
                    r.getBigDecimal(5),
                    r.getBoolean(6),
                    r.getBigDecimal(7),
                    r.getBigDecimal(8)),
            s.branchId());
    if (items.size() > 10000)
      throw BusinessException.invalid("El catálogo supera el tamaño imprimible.");
    return j.queryForObject(
        "SELECT e.nombre_comercial,s.nombre,s.direccion,s.telefono FROM sucursales s JOIN empresa e ON e.id=s.empresa_id WHERE s.id=?",
        (r, n) ->
            new Menu(
                r.getString(1),
                r.getString(2),
                r.getString(3),
                r.getString(4),
                Instant.now(),
                items),
        s.branchId());
  }
}
