package com.spiedopos.catalog.infrastructure;

import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.platform.api.*;
import jakarta.servlet.http.HttpSession;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/catalog/{branchId}/products/{productId}/pricing")
@Transactional(readOnly = true)
public class ProductPricingController {
  public record Input(
      boolean variable,
      String price,
      String minimum,
      String maximum,
      List<String> quickPrices,
      Boolean offered,
      String revision) {}

  public record Pricing(
      String price,
      boolean variable,
      String minimum,
      String maximum,
      List<String> quickPrices,
      boolean offered,
      String revision) {}

  private final JdbcTemplate j;
  private final CurrentAccess access;
  private final CatalogStore catalog;
  private final com.fasterxml.jackson.databind.ObjectMapper json;

  public ProductPricingController(
      JdbcTemplate j,
      CurrentAccess access,
      CatalogStore catalog,
      com.fasterxml.jackson.databind.ObjectMapper json) {
    this.j = j;
    this.access = access;
    this.catalog = catalog;
    this.json = json;
  }

  private CurrentAccess.Scope scope(String branch, Long user, HttpSession session) {
    var s = access.selected(user, session);
    if (s.branchId() != Values.id(branch))
      throw new BusinessException(BusinessException.Kind.FORBIDDEN, "Vuelve a elegir el local.");
    return s;
  }

  private Pricing read(CurrentAccess.Scope s, long product) {
    catalog.get(s, product);
    var rows =
        j.query(
            "SELECT precio_venta,precio_variable,precio_minimo,precio_maximo,precios_rapidos::text,activo,revision_precio FROM productos_sucursal WHERE sucursal_id=? AND producto_id=?",
            (r, n) ->
                new Pricing(
                    r.getBigDecimal(1).toPlainString(),
                    r.getBoolean(2),
                    r.getString(3),
                    r.getString(4),
                    prices(r.getString(5)),
                    r.getBoolean(6),
                    r.getString(7)),
            s.branchId(),
            product);
    return rows.isEmpty()
        ? new Pricing("0.00", false, null, null, List.of(), true, "0")
        : rows.getFirst();
  }

  private List<String> prices(String value) {
    try {
      return json.readValue(
          value, new com.fasterxml.jackson.core.type.TypeReference<List<String>>() {});
    } catch (Exception e) {
      throw new IllegalStateException("Configuración de precios inválida", e);
    }
  }

  @GetMapping
  public Pricing get(
      @PathVariable String branchId,
      @PathVariable String productId,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session) {
    return read(scope(branchId, user, session), Values.id(productId));
  }

  @PutMapping
  @Transactional
  public Pricing save(
      @PathVariable String branchId,
      @PathVariable String productId,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session,
      @RequestBody Input input) {
    var s = scope(branchId, user, session);
    long product = Values.id(productId);
    access.require(user, s.branchId(), "GESTIONAR_PRECIOS");
    catalog.get(s, product);
    j.queryForObject("SELECT id FROM productos WHERE id=? FOR UPDATE", Long.class, product);
    var revisions =
        j.queryForList(
            "SELECT revision_precio::text FROM productos_sucursal WHERE sucursal_id=? AND producto_id=? FOR UPDATE",
            String.class,
            s.branchId(),
            product);
    if (revisions.isEmpty()) access.requireSharedCatalog(user);
    if (input == null
        || input.offered() == null
        || !Objects.equals(input.revision(), revisions.isEmpty() ? "0" : revisions.getFirst()))
      throw new BusinessException(
          BusinessException.Kind.CONFLICT, "Cambió el precio. Actualiza antes de guardar.");
    BigDecimal minimum = null, maximum = null, price;
    var quick = new ArrayList<String>();
    if (input.variable()) {
      minimum = Values.decimal(input.minimum(), 12, 2, true, "Precio mínimo");
      maximum = Values.decimal(input.maximum(), 12, 2, true, "Precio máximo");
      if (maximum.compareTo(minimum) < 0)
        throw BusinessException.invalid("El máximo no puede ser menor al mínimo.");
      if (input.quickPrices() == null
          || input.quickPrices().isEmpty()
          || input.quickPrices().size() > 8)
        throw BusinessException.invalid("Configura entre uno y ocho botones de precio.");
      for (String text : input.quickPrices()) {
        var p = Values.decimal(text, 12, 2, true, "Precio rápido").setScale(2);
        if (p.compareTo(minimum) < 0
            || p.compareTo(maximum) > 0
            || quick.contains(p.toPlainString()))
          throw BusinessException.invalid(
              "Los botones deben tener precios distintos dentro del rango.");
        quick.add(p.toPlainString());
      }
      price = minimum;
    } else price = Values.decimal(input.price(), 12, 2, false, "Precio fijo");
    String encoded;
    try {
      encoded = json.writeValueAsString(quick);
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
    j.queryForObject(
        "SELECT set_config('spiedo.usuario_id',?,true)", String.class, Long.toString(user));
    j.update(
        "INSERT INTO productos_sucursal(sucursal_id,producto_id,precio_venta,activo,precio_variable,precio_minimo,precio_maximo,precios_rapidos) VALUES(?,?,?,?,?,?,?,?::jsonb) ON CONFLICT(sucursal_id,producto_id) DO UPDATE SET precio_venta=excluded.precio_venta,activo=excluded.activo,precio_variable=excluded.precio_variable,precio_minimo=excluded.precio_minimo,precio_maximo=excluded.precio_maximo,precios_rapidos=excluded.precios_rapidos",
        s.branchId(),
        product,
        price,
        input.offered(),
        input.variable(),
        minimum,
        maximum,
        encoded);
    return read(s, product);
  }
}
