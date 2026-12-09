package com.spiedopos.inventory.infrastructure.reference;

import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.inventory.application.reference.IngredientRules;
import com.spiedopos.inventory.domain.reference.IngredientData.*;
import com.spiedopos.media.api.Photos;
import com.spiedopos.platform.api.*;
import java.sql.*;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class IngredientStore {
  private final JdbcTemplate jdbc;
  private final CurrentAccess access;
  private final Photos photos;

  public IngredientStore(JdbcTemplate jdbc, CurrentAccess access, Photos photos) {
    this.jdbc = jdbc;
    this.access = access;
    this.photos = photos;
  }

  private void allowed(CurrentAccess.Scope scope) {
    access.require(scope.userId(), scope.branchId(), "GESTIONAR_CATALOGO");
    access.requireSharedCatalog(scope.userId());
  }

  private void context(CurrentAccess.Scope scope) {
    allowed(scope);
    jdbc.queryForObject(
        "SELECT set_config('spiedo.usuario_id',?,true)",
        String.class,
        Long.toString(scope.userId()));
  }

  private static final String SELECT =
      """
    SELECT i.*,c.nombre categoria,u.simbolo,NOT coalesce(inv.costo_confirmado,inv.costo_unitario_promedio>0,false) costo_pendiente
    FROM insumos i JOIN categorias_insumo c ON c.id=i.categoria_id JOIN unidades_medida u ON u.id=i.unidad_medida_id
    LEFT JOIN inventario_sucursal inv ON inv.insumo_id=i.id AND inv.sucursal_id=?
    """;

  private Ingredient map(ResultSet rs, int n) throws SQLException {
    return new Ingredient(
        rs.getLong("id"),
        rs.getString("codigo"),
        rs.getString("nombre"),
        rs.getString("descripcion"),
        rs.getLong("categoria_id"),
        rs.getString("categoria"),
        rs.getLong("unidad_medida_id"),
        rs.getString("simbolo"),
        rs.getString("naturaleza"),
        rs.getBoolean("activo"),
        rs.getString("imagen_url"),
        rs.getTimestamp("updated_at").toInstant(),
        rs.getBoolean("costo_pendiente"),
        rs.getString("control_stock"));
  }

  public Page list(CurrentAccess.Scope scope, String query, int page, int size) {
    return list(scope, query, page, size, true);
  }

  public Page list(
      CurrentAccess.Scope scope, String query, int page, int size, boolean includeInactive) {
    allowed(scope);
    if (page < 0 || page > 100000 || size < 1 || size > 100)
      throw BusinessException.invalid("Revisa la página solicitada.");
    String q = Values.optional(query, 100);
    q = q == null ? "" : q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    String like = "%" + q + "%";
    var items =
        jdbc.query(
            SELECT
                + " WHERE (? OR i.activo) AND (i.nombre ILIKE ? OR i.codigo ILIKE ?) ORDER BY i.nombre,i.id LIMIT ? OFFSET ?",
            this::map,
            scope.branchId(),
            includeInactive,
            like,
            like,
            size,
            (long) page * size);
    long total =
        jdbc.queryForObject(
            "SELECT count(*) FROM insumos WHERE (? OR activo) AND (nombre ILIKE ? OR codigo ILIKE ?)",
            Long.class,
            includeInactive,
            like,
            like);
    return new Page(items, page, size, total);
  }

  public Ingredient get(CurrentAccess.Scope scope, long id) {
    allowed(scope);
    var items = jdbc.query(SELECT + " WHERE i.id=?", this::map, scope.branchId(), id);
    if (items.isEmpty()) throw BusinessException.missing();
    return items.getFirst();
  }

  public Options options(CurrentAccess.Scope scope) {
    allowed(scope);
    return new Options(
        jdbc.query(
            "SELECT id,nombre FROM categorias_insumo ORDER BY nombre,id LIMIT 500",
            (rs, n) -> new Choice(rs.getLong(1), rs.getString(2), null, true)),
        jdbc.query(
            "SELECT id,nombre,simbolo,permite_decimales FROM unidades_medida ORDER BY id",
            (rs, n) ->
                new Choice(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getBoolean(4))));
  }

  @Transactional
  public Choice category(CurrentAccess.Scope scope, CategoryInput input) {
    context(scope);
    String name = Values.text(input.name(), 100, "Nombre de categoría");
    long id =
        jdbc.queryForObject(
            "INSERT INTO categorias_insumo(nombre) VALUES(?) RETURNING id", Long.class, name);
    return new Choice(id, name, null, true);
  }

  private void references(Input input) {
    if (!Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS(SELECT 1 FROM categorias_insumo c CROSS JOIN unidades_medida u WHERE c.id=? AND u.id=?)",
            Boolean.class,
            Values.id(input.categoryId()),
            Values.id(input.unitId()))))
      throw BusinessException.invalid("Elige una categoría y una unidad válidas.");
  }

  @Transactional
  public Ingredient create(CurrentAccess.Scope scope, Input input) {
    context(scope);
    IngredientRules.validate(input);
    references(input);
    if (input.stockControl() != null
        && !Set.of("AUTOMATICO", "MANUAL", "SIN_CONTROL").contains(input.stockControl()))
      throw BusinessException.invalid("Elige cómo controlar las existencias.");
    String code = Values.optional(input.code(), 40);
    if (code == null) code = "I-" + UUID.randomUUID().toString().substring(0, 12);
    long id =
        jdbc.queryForObject(
            "INSERT INTO insumos(categoria_id,unidad_medida_id,codigo,nombre,descripcion,naturaleza,activo,control_stock) VALUES(?,?,?,?,?,?,?,?) RETURNING id",
            Long.class,
            Values.id(input.categoryId()),
            Values.id(input.unitId()),
            code.toUpperCase(Locale.ROOT),
            input.name().strip(),
            Values.optional(input.description(), 2000),
            input.nature(),
            input.active(),
            Objects.toString(input.stockControl(), "AUTOMATICO"));
    return get(scope, id);
  }

  private Ingredient locked(CurrentAccess.Scope scope, long id, Instant revision) {
    if (jdbc.queryForList("SELECT id FROM insumos WHERE id=? FOR UPDATE", Long.class, id).isEmpty())
      throw BusinessException.missing();
    var old = get(scope, id);
    if (!Objects.equals(old.revision(), revision)) throw BusinessException.conflict();
    return old;
  }

  @Transactional
  public Ingredient update(CurrentAccess.Scope scope, long id, Input input) {
    context(scope);
    IngredientRules.validate(input);
    references(input);
    if (input.stockControl() != null
        && !Set.of("AUTOMATICO", "MANUAL", "SIN_CONTROL").contains(input.stockControl()))
      throw BusinessException.invalid("Elige cómo controlar las existencias.");
    var old = locked(scope, id, input.revision());
    if (old.unitId() != Values.id(input.unitId()) || !old.nature().equals(input.nature()))
      throw BusinessException.invalid(
          "La unidad y el tipo se conservan para proteger recetas e historial. Crea otro ingrediente si necesitas cambiarlos.");
    jdbc.update(
        "UPDATE insumos SET codigo=?,nombre=?,descripcion=?,categoria_id=?,activo=?,control_stock=coalesce(?,control_stock) WHERE id=?",
        Values.text(input.code(), 40, "Código").toUpperCase(Locale.ROOT),
        input.name().strip(),
        Values.optional(input.description(), 2000),
        Values.id(input.categoryId()),
        input.active(),
        input.stockControl(),
        id);
    return get(scope, id);
  }

  @Transactional
  public void remove(CurrentAccess.Scope scope, long id, Instant revision) {
    context(scope);
    if (jdbc.queryForList("SELECT id FROM insumos WHERE id=? FOR UPDATE", Long.class, id).isEmpty())
      throw BusinessException.missing();
    var current = get(scope, id);
    if (!current.active()) return;
    if (revision == null || !revision.equals(current.revision()))
      throw BusinessException.conflict();
    if (Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS(SELECT 1 FROM inventario_sucursal WHERE insumo_id=? AND stock_actual>0)",
            Boolean.class,
            id)))
      throw new BusinessException(
          BusinessException.Kind.CONFLICT,
          "Este ingrediente todavía tiene existencias en algún local. Revisa su inventario antes de eliminarlo.");
    if (Boolean.TRUE.equals(
        jdbc.queryForObject(
            """
        SELECT EXISTS(SELECT 1 FROM recetas_escandallo re JOIN recetas r ON r.id=re.receta_id
        JOIN productos p ON p.id=r.producto_id WHERE re.insumo_id=? AND r.estado IN ('BORRADOR','PUBLICADA') AND p.archivado_at IS NULL)
        OR EXISTS(SELECT 1 FROM producto_modificadores pm JOIN productos p ON p.id=pm.producto_id
        LEFT JOIN modificador_insumos mi ON mi.modificador_id=pm.modificador_id
        WHERE pm.activo AND p.archivado_at IS NULL AND (pm.insumo_omitido_id=? OR mi.insumo_id=?))
        """,
            Boolean.class,
            id,
            id,
            id)))
      throw new BusinessException(
          BusinessException.Kind.CONFLICT,
          "Se utiliza en una receta, producto por unidad o preferencia actual. Reemplázalo o retira esa configuración antes de eliminarlo.");
    jdbc.update("UPDATE insumos SET activo=false WHERE id=?", id);
  }

  @Transactional
  public void removeCategory(CurrentAccess.Scope scope, long id) {
    context(scope);
    if (jdbc.queryForList("SELECT id FROM categorias_insumo WHERE id=? FOR UPDATE", Long.class, id)
        .isEmpty()) throw BusinessException.missing();
    if (Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS(SELECT 1 FROM insumos WHERE categoria_id=?)", Boolean.class, id)))
      throw new BusinessException(
          BusinessException.Kind.CONFLICT,
          "Esta categoría tiene ingredientes. Cámbialos de categoría antes de eliminarla.");
    jdbc.update(
        "INSERT INTO registro_eventos_auditoria(usuario_id,tabla_afectada,registro_id,accion,datos_anteriores) SELECT ?,'categorias_insumo',id::text,'DELETE',jsonb_build_object('nombre',nombre) FROM categorias_insumo WHERE id=?",
        scope.userId(),
        id);
    jdbc.update("DELETE FROM categorias_insumo WHERE id=?", id);
  }

  @Transactional
  public Ingredient photo(CurrentAccess.Scope scope, long id, byte[] upload, Instant revision) {
    context(scope);
    var old = locked(scope, id, revision);
    String ref = upload == null ? null : photos.save(upload);
    jdbc.update("UPDATE insumos SET imagen_url=? WHERE id=?", ref, id);
    photos.discardUnused(old.imageUrl());
    return get(scope, id);
  }
}
