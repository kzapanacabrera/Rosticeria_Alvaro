package com.spiedopos.catalog.infrastructure;

import com.spiedopos.catalog.domain.ProductOptions.*;
import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.platform.api.*;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class ProductOptionsStore {
  private final JdbcTemplate jdbc;
  private final CurrentAccess access;

  public ProductOptionsStore(JdbcTemplate jdbc, CurrentAccess access) {
    this.jdbc = jdbc;
    this.access = access;
  }

  private void allowed(CurrentAccess.Scope s) {
    access.require(s.userId(), s.branchId(), "GESTIONAR_CATALOGO");
    access.requireSharedCatalog(s.userId());
  }

  public Product get(CurrentAccess.Scope s, long product) {
    allowed(s);
    var names = jdbc.queryForList("SELECT nombre FROM productos WHERE id=?", String.class, product);
    if (names.isEmpty()) throw BusinessException.missing();
    var options =
        jdbc.query(
            """
        SELECT m.id,m.nombre,pm.modo_consumo,pm.grupo_exclusion,CASE WHEN pm.modo_consumo='SUSTITUIR' THEN mi.insumo_id ELSE coalesce(pm.insumo_omitido_id,mi.insumo_id) END ingrediente,
        i.nombre ingrediente_nombre,u.simbolo,mi.cantidad_delta,pm.activo AND m.activo activo,pm.grupo_opcion_id,pm.insumo_omitido_id,old_i.nombre sustituido_nombre
        FROM producto_modificadores pm JOIN modificadores m ON m.id=pm.modificador_id
        LEFT JOIN modificador_insumos mi ON mi.modificador_id=m.id
        LEFT JOIN insumos old_i ON old_i.id=pm.insumo_omitido_id
        LEFT JOIN insumos i ON i.id=CASE WHEN pm.modo_consumo='SUSTITUIR' THEN mi.insumo_id ELSE coalesce(pm.insumo_omitido_id,mi.insumo_id) END
        LEFT JOIN unidades_medida u ON u.id=i.unidad_medida_id
        WHERE pm.producto_id=? AND pm.es_preferencia_mostrador ORDER BY activo DESC,m.id DESC LIMIT 100
        """,
            (rs, n) ->
                new Item(
                    rs.getLong("id"),
                    rs.getString("nombre"),
                    rs.getString("modo_consumo"),
                    rs.getString("grupo_exclusion"),
                    rs.getObject("ingrediente", Long.class),
                    rs.getString("ingrediente_nombre"),
                    rs.getString("simbolo"),
                    rs.getBigDecimal("cantidad_delta"),
                    rs.getBoolean("activo"),
                    rs.getObject("grupo_opcion_id", Long.class),
                    rs.getObject("insumo_omitido_id", Long.class),
                    rs.getString("sustituido_nombre")),
            product);
    var config =
        jdbc.queryForMap(
            "SELECT pedir_opciones,version_opciones FROM productos WHERE id=?", product);
    var groups =
        jdbc.query(
            "SELECT id,nombre,minimo,maximo,activo FROM producto_grupos_opciones WHERE producto_id=? ORDER BY id",
            (r, n) ->
                new Group(r.getLong(1), r.getString(2), r.getInt(3), r.getInt(4), r.getBoolean(5)),
            product);
    return new Product(
        product,
        names.getFirst(),
        options,
        (Boolean) config.get("pedir_opciones"),
        ((Number) config.get("version_opciones")).longValue(),
        groups);
  }

  private void writing(CurrentAccess.Scope s, long product) {
    allowed(s);
    jdbc.queryForObject(
        "SELECT set_config('spiedo.usuario_id',?,true)", String.class, Long.toString(s.userId()));
    if (jdbc.queryForList("SELECT id FROM productos WHERE id=? FOR UPDATE", Long.class, product)
        .isEmpty()) throw BusinessException.missing();
  }

  @Transactional
  public Product save(CurrentAccess.Scope s, long product, Long replacing, Input input) {
    writing(s, product);
    String name = Values.text(input.name(), 100, "Nombre de la preferencia");
    if (input.kind() == null
        || !Set.of("PREFERENCIA", "OMITIR", "EXTRA", "SUSTITUIR").contains(input.kind()))
      throw BusinessException.invalid("Elige cómo se prepara esta opción.");
    String group = Values.optional(input.exclusiveGroup(), 30);
    if (group != null && (!group.equals("CORTE") || !input.kind().equals("PREFERENCIA")))
      throw BusinessException.invalid(
          "La elección de corte corresponde a indicaciones del pedido.");
    Long optionGroup = input.groupId() == null ? null : Values.id(input.groupId());
    if (optionGroup != null
        && jdbc.queryForList(
                "SELECT id FROM producto_grupos_opciones WHERE id=? AND producto_id=? AND activo FOR SHARE",
                Long.class,
                optionGroup,
                product)
            .isEmpty()) throw BusinessException.invalid("Elige un grupo activo de este producto.");
    if (optionGroup != null && group != null)
      throw BusinessException.invalid(
          "Usa un grupo del pedido o la elección anterior de corte, no ambos.");
    Long replaced =
        input.kind().equals("SUSTITUIR") ? Values.id(input.replacedIngredientId()) : null;
    long ingredient = 0;
    BigDecimal quantity = null;
    if (!input.kind().equals("PREFERENCIA")) {
      ingredient = Values.id(input.ingredientId());
      if (!Boolean.TRUE.equals(
          jdbc.queryForObject(
              "SELECT EXISTS(SELECT 1 FROM insumos WHERE id=? AND activo)",
              Boolean.class,
              ingredient))) throw BusinessException.invalid("Elige un ingrediente activo.");
      if (Set.of("OMITIR", "SUSTITUIR").contains(input.kind())
          && !Boolean.TRUE.equals(
              jdbc.queryForObject(
                  "SELECT EXISTS(SELECT 1 FROM recetas r JOIN recetas_escandallo re ON re.receta_id=r.id WHERE r.producto_id=? AND r.estado='PUBLICADA' AND re.insumo_id=?)",
                  Boolean.class,
                  product,
                  replaced == null ? ingredient : replaced)))
        throw BusinessException.invalid(
            "Ese ingrediente no está en la receta publicada del producto.");
      if (input.kind().equals("SUSTITUIR")
          && (replaced == ingredient
              || optionGroup == null
              || jdbc.queryForObject(
                      "SELECT maximo FROM producto_grupos_opciones WHERE id=?",
                      Integer.class,
                      optionGroup)
                  != 1))
        throw BusinessException.invalid(
            "Para sustituir, elige otro ingrediente y un grupo con una sola respuesta.");
      if (Set.of("EXTRA", "SUSTITUIR").contains(input.kind()))
        quantity = Values.decimal(input.quantity(), 16, 6, true, "Cantidad por porción");
    }
    if (ingredient > 0
        && jdbc.queryForList(
                "SELECT id FROM insumos WHERE id=? AND activo FOR SHARE", Long.class, ingredient)
            .isEmpty()) throw BusinessException.invalid("Elige un ingrediente activo.");
    if (replacing != null) {
      if (jdbc.update(
              "UPDATE producto_modificadores SET activo=false WHERE producto_id=? AND modificador_id=? AND es_preferencia_mostrador AND activo",
              product,
              replacing)
          != 1) throw BusinessException.conflict();
    } else if (jdbc.queryForObject(
            "SELECT count(*) FROM producto_modificadores WHERE producto_id=? AND es_preferencia_mostrador AND activo",
            Integer.class,
            product)
        >= 20)
      throw BusinessException.invalid("Un producto admite hasta veinte preferencias activas.");
    if (Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS(SELECT 1 FROM producto_modificadores pm JOIN modificadores m ON m.id=pm.modificador_id WHERE pm.producto_id=? AND pm.activo AND pm.es_preferencia_mostrador AND lower(m.nombre)=lower(?))",
            Boolean.class,
            product,
            name)))
      throw BusinessException.invalid("Ya hay una preferencia activa con ese nombre.");
    long id =
        jdbc.queryForObject(
            "INSERT INTO modificadores(nombre) VALUES(?) RETURNING id", Long.class, name);
    jdbc.update(
        "INSERT INTO producto_modificadores(producto_id,modificador_id,es_preferencia_mostrador,grupo_exclusion,modo_consumo,insumo_omitido_id,grupo_opcion_id) VALUES(?,?,true,?,?,?,?)",
        product,
        id,
        group,
        input.kind(),
        input.kind().equals("OMITIR") ? Long.valueOf(ingredient) : replaced,
        optionGroup);
    if (quantity != null)
      jdbc.update(
          "INSERT INTO modificador_insumos(modificador_id,insumo_id,cantidad_delta) VALUES(?,?,?)",
          id,
          ingredient,
          quantity);
    audit(s, product, id, "INSERT");
    return get(s, product);
  }

  @Transactional
  public Product disable(CurrentAccess.Scope s, long product, long option) {
    writing(s, product);
    if (jdbc.update(
            "UPDATE producto_modificadores SET activo=false WHERE producto_id=? AND modificador_id=? AND es_preferencia_mostrador AND activo",
            product,
            option)
        != 1) throw BusinessException.conflict();
    audit(s, product, option, "UPDATE");
    return get(s, product);
  }

  private void revision(long product, String expected) {
    if (expected == null
        || jdbc.queryForObject(
                "SELECT version_opciones FROM productos WHERE id=?", Long.class, product)
            != Values.id(expected))
      throw new BusinessException(
          BusinessException.Kind.CONFLICT, "Cambió la configuración. Actualiza antes de guardar.");
  }

  @Transactional
  public Product enable(CurrentAccess.Scope s, long product, EnabledInput input) {
    writing(s, product);
    revision(product, input.revision());
    jdbc.update("UPDATE productos SET pedir_opciones=? WHERE id=?", input.enabled(), product);
    audit(s, product, 0, "UPDATE");
    return get(s, product);
  }

  @Transactional
  public Product group(CurrentAccess.Scope s, long product, Long id, GroupInput input) {
    writing(s, product);
    revision(product, input.revision());
    String name = Values.text(input.name(), 60, "Pregunta del pedido");
    if (input.minimum() == null
        || input.maximum() == null
        || input.minimum() < 0
        || input.maximum() < 1
        || input.maximum() > 8
        || input.minimum() > input.maximum())
      throw BusinessException.invalid("Revisa cuántas respuestas se permiten.");
    if (id == null) {
      if (jdbc.queryForObject(
              "SELECT count(*) FROM producto_grupos_opciones WHERE producto_id=? AND activo",
              Integer.class,
              product)
          >= 6) throw BusinessException.invalid("Usa hasta seis preguntas por producto.");
      jdbc.update(
          "INSERT INTO producto_grupos_opciones(producto_id,nombre,minimo,maximo) VALUES(?,?,?,?)",
          product,
          name,
          input.minimum(),
          input.maximum());
    } else {
      if (input.maximum() > 1
          && Boolean.TRUE.equals(
              jdbc.queryForObject(
                  "SELECT EXISTS(SELECT 1 FROM producto_modificadores WHERE producto_id=? AND grupo_opcion_id=? AND activo AND modo_consumo='SUSTITUIR')",
                  Boolean.class,
                  product,
                  id)))
        throw BusinessException.invalid(
            "Un grupo con sustituciones debe permitir una sola respuesta.");
      if (jdbc.update(
              "UPDATE producto_grupos_opciones SET nombre=?,minimo=?,maximo=? WHERE id=? AND producto_id=? AND activo",
              name,
              input.minimum(),
              input.maximum(),
              id,
              product)
          != 1) throw BusinessException.conflict();
    }
    audit(s, product, id == null ? 0 : id, "UPDATE");
    return get(s, product);
  }

  @Transactional
  public Product disableGroup(CurrentAccess.Scope s, long product, long group, EnabledInput input) {
    writing(s, product);
    revision(product, input.revision());
    if (jdbc.update(
            "UPDATE producto_grupos_opciones SET activo=false WHERE id=? AND producto_id=? AND activo",
            group,
            product)
        != 1) throw BusinessException.conflict();
    jdbc.update(
        "UPDATE producto_modificadores SET activo=false WHERE producto_id=? AND grupo_opcion_id=? AND activo",
        product,
        group);
    audit(s, product, group, "UPDATE");
    return get(s, product);
  }

  private void audit(CurrentAccess.Scope s, long product, long option, String action) {
    jdbc.update(
        "INSERT INTO registro_eventos_auditoria(usuario_id,tabla_afectada,registro_id,accion,datos_nuevos) VALUES(?,'producto_modificadores',?,?,jsonb_build_object('productoId',?::text,'modificadorId',?::text))",
        s.userId(),
        product + ":" + option,
        action,
        Long.toString(product),
        Long.toString(option));
  }
}
