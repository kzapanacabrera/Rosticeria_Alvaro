package com.spiedopos.inventory.infrastructure.reference;

import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.platform.api.*;
import jakarta.servlet.http.HttpSession;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/ingredients/{branchId}/{id}/presentations")
@Transactional(readOnly = true)
public class IngredientPackages {
  public record Choice(long id, String name, String symbol) {}

  public record Item(long id, String name, long unitId, String unit, BigDecimal factor) {}

  public record Data(
      long ingredientId,
      String name,
      String baseUnit,
      List<Item> items,
      List<Choice> units,
      boolean canManage) {}

  public record Input(String name, String unitId, String factor) {}

  private final CurrentAccess access;
  private final JdbcTemplate jdbc;

  public IngredientPackages(CurrentAccess access, JdbcTemplate jdbc) {
    this.access = access;
    this.jdbc = jdbc;
  }

  private CurrentAccess.Scope scope(String branch, Long user, HttpSession session) {
    var s = access.selected(user, session);
    if (s.branchId() != Values.id(branch))
      throw new BusinessException(
          BusinessException.Kind.FORBIDDEN, "La sucursal cambió. Actualiza la pantalla.");
    if (!s.has("RECIBIR_COMPRA")) access.require(user, s.branchId(), "VER_CATALOGO");
    return s;
  }

  private Data data(CurrentAccess.Scope s, long id) {
    var ingredients =
        jdbc.queryForList(
            "SELECT i.nombre,u.simbolo FROM insumos i JOIN unidades_medida u ON u.id=i.unidad_medida_id WHERE i.id=? AND i.activo",
            id);
    if (ingredients.isEmpty()) throw BusinessException.invalid("Selecciona un ingrediente activo.");
    var row = ingredients.getFirst();
    return new Data(
        id,
        (String) row.get("nombre"),
        (String) row.get("simbolo"),
        jdbc.query(
            "SELECT ip.id,ip.nombre,ip.unidad_compra_id,u.simbolo,ip.factor_a_unidad_base FROM insumo_presentaciones ip JOIN unidades_medida u ON u.id=ip.unidad_compra_id WHERE ip.insumo_id=? ORDER BY ip.id LIMIT 100",
            (r, n) ->
                new Item(
                    r.getLong(1), r.getString(2), r.getLong(3), r.getString(4), r.getBigDecimal(5)),
            id),
        jdbc.query(
            "SELECT id,nombre,simbolo FROM unidades_medida ORDER BY nombre,id LIMIT 100",
            (r, n) -> new Choice(r.getLong(1), r.getString(2), r.getString(3))),
        access.canManageSharedCatalog(s.userId()));
  }

  @GetMapping
  public Data get(
      @PathVariable String branchId,
      @PathVariable String id,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session) {
    return data(scope(branchId, user, session), Values.id(id));
  }

  @PostMapping
  @Transactional
  public Data create(
      @PathVariable String branchId,
      @PathVariable String id,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session,
      @RequestBody Input input) {
    if (input == null) throw BusinessException.invalid("Completa la presentación de compra.");
    var s = scope(branchId, user, session);
    access.requireSharedCatalog(user);
    long ingredient = Values.id(id);
    jdbc.queryForList("SELECT id FROM insumos WHERE id=? FOR UPDATE", ingredient);
    var previous = data(s, ingredient);
    if (previous.items().size() >= 100)
      throw BusinessException.invalid(
          "Este insumo ya tiene cien presentaciones. Revisa las existentes.");
    String name = Values.text(input.name(), 100, "Nombre de la presentación");
    BigDecimal factor = Values.decimal(input.factor(), 16, 6, true, "Contenido por presentación");
    long unit = Values.id(input.unitId());
    if (previous.units().stream().noneMatch(u -> u.id() == unit))
      throw BusinessException.invalid("Elige una unidad de compra válida.");
    jdbc.update(
        "INSERT INTO insumo_presentaciones(insumo_id,nombre,unidad_compra_id,factor_a_unidad_base) VALUES(?,?,?,?)",
        ingredient,
        name,
        unit,
        factor);
    jdbc.update(
        "INSERT INTO registro_eventos_auditoria(usuario_id,tabla_afectada,registro_id,accion,datos_nuevos) VALUES(?,'insumo_presentaciones',?,'INSERT',jsonb_build_object('nombre',?::text,'factor',?::numeric))",
        user,
        Long.toString(ingredient),
        name,
        factor);
    return data(s, ingredient);
  }

  @DeleteMapping("/{presentationId}")
  @Transactional
  @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
  public void remove(
      @PathVariable String branchId,
      @PathVariable String id,
      @PathVariable String presentationId,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session) {
    var s = scope(branchId, user, session);
    access.requireSharedCatalog(user);
    long ingredient = Values.id(id), presentation = Values.id(presentationId);
    jdbc.queryForList("SELECT id FROM insumos WHERE id=? FOR UPDATE", ingredient);
    var rows =
        jdbc.queryForList(
            "SELECT ip.*,u.simbolo, i.unidad_medida_id FROM insumo_presentaciones ip JOIN insumos i ON i.id=ip.insumo_id JOIN unidades_medida u ON u.id=i.unidad_medida_id WHERE ip.id=? AND ip.insumo_id=? FOR UPDATE OF ip",
            presentation,
            ingredient);
    if (rows.isEmpty()) throw BusinessException.missing();
    var row = rows.getFirst();
    if (BigDecimal.ONE.compareTo((BigDecimal) row.get("factor_a_unidad_base")) == 0
        && row.get("unidad_compra_id").equals(row.get("unidad_medida_id"))
        && jdbc.queryForObject(
                "SELECT count(*) FROM insumo_presentaciones WHERE insumo_id=? AND unidad_compra_id=? AND factor_a_unidad_base=1",
                Long.class,
                ingredient,
                row.get("unidad_medida_id"))
            <= 1)
      throw new BusinessException(
          BusinessException.Kind.CONFLICT,
          "La unidad base del inventario se conserva para comprar y registrar unidades sueltas.");
    if (Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS(SELECT 1 FROM compra_detalles WHERE presentacion_id=?)",
            Boolean.class,
            presentation)))
      throw new BusinessException(
          BusinessException.Kind.CONFLICT,
          "Esta presentación ya se utilizó en una compra y se conserva para su historial. Puedes crear otra presentación.");
    jdbc.queryForObject(
        "SELECT set_config('spiedo.usuario_id',?,true)", String.class, Long.toString(user));
    jdbc.update(
        "INSERT INTO registro_eventos_auditoria(usuario_id,tabla_afectada,registro_id,accion,datos_anteriores) VALUES(?,'insumo_presentaciones',?,'DELETE',jsonb_build_object('insumo_id',?::text,'nombre',?::text))",
        user,
        Long.toString(presentation),
        Long.toString(ingredient),
        row.get("nombre"));
    jdbc.update(
        "DELETE FROM insumo_presentaciones WHERE id=? AND insumo_id=?", presentation, ingredient);
  }
}
