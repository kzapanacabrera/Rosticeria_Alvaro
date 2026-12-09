package com.spiedopos.catalog.infrastructure;

import com.spiedopos.catalog.application.CatalogRules;
import com.spiedopos.catalog.domain.CatalogData.*;
import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.media.api.Photos;
import com.spiedopos.platform.api.*;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class CatalogStore {
  private final JdbcTemplate jdbc;
  private final CurrentAccess access;
  private final Photos photos;
  private final com.spiedopos.inventory.api.DirectInventory directInventory;

  public CatalogStore(
      JdbcTemplate jdbc,
      CurrentAccess access,
      Photos photos,
      com.spiedopos.inventory.api.DirectInventory directInventory) {
    this.jdbc = jdbc;
    this.access = access;
    this.photos = photos;
    this.directInventory = directInventory;
  }

  private void context(long userId) {
    jdbc.queryForObject(
        "SELECT set_config('spiedo.usuario_id',?,true)", String.class, Long.toString(userId));
  }

  private void read(CurrentAccess.Scope scope) {
    access.require(scope.userId(), scope.branchId(), "VER_CATALOGO");
  }

  private void manage(CurrentAccess.Scope scope) {
    read(scope);
    access.requireSharedCatalog(scope.userId());
    context(scope.userId());
  }

  private void lockProduct(long productId) {
    if (jdbc.queryForList(
            "SELECT id FROM productos WHERE id=? AND archivado_at IS NULL FOR UPDATE",
            Long.class,
            productId)
        .isEmpty()) throw BusinessException.missing();
  }

  private static Instant time(ResultSet rs, String column) throws SQLException {
    var t = rs.getTimestamp(column);
    return t == null ? null : t.toInstant();
  }

  private static final String SELECT =
      """
    SELECT p.*,c.nombre categoria,ps.precio_venta,ps.activo ofrecido,ps.updated_at precio_revision,ps.precio_variable,ps.precio_maximo,
      ps.producto_id IS NOT NULL configurado,
      (SELECT r.version FROM recetas r WHERE r.producto_id=p.id AND r.estado='PUBLICADA') receta_version,
      (SELECT r.id FROM recetas r WHERE r.producto_id=p.id AND r.estado='PUBLICADA') receta_publicada,
      CASE WHEN p.tipo_venta='DIRECTA' THEN (SELECT re.insumo_id FROM recetas_escandallo re JOIN recetas r ON r.id=re.receta_id WHERE r.producto_id=p.id AND r.estado='PUBLICADA' LIMIT 1) END insumo_directo,
      CASE WHEN p.tipo_venta='DIRECTA' THEN (SELECT re.cantidad_neta FROM recetas_escandallo re JOIN recetas r ON r.id=re.receta_id WHERE r.producto_id=p.id AND r.estado='PUBLICADA' LIMIT 1) END cantidad_directa
    FROM productos p JOIN categorias_producto c ON c.id=p.categoria_id
    LEFT JOIN productos_sucursal ps ON ps.producto_id=p.id AND ps.sucursal_id=?
    """;

  private Product product(ResultSet rs, int row) throws SQLException {
    return new Product(
        rs.getLong("id"),
        rs.getString("codigo"),
        rs.getString("nombre"),
        rs.getString("descripcion"),
        rs.getLong("categoria_id"),
        rs.getString("categoria"),
        rs.getString("imagen_url"),
        rs.getBoolean("activo"),
        rs.getBoolean("configurado"),
        rs.getBoolean("ofrecido"),
        rs.getBigDecimal("precio_venta"),
        time(rs, "updated_at"),
        time(rs, "precio_revision"),
        (Integer) rs.getObject("receta_version"),
        rs.getString("tipo_venta"),
        rs.getObject("insumo_directo", Long.class),
        rs.getBigDecimal("cantidad_directa"),
        rs.getObject("receta_publicada", Long.class),
        rs.getBoolean("precio_variable"),
        rs.getBigDecimal("precio_maximo"));
  }

  public Page list(CurrentAccess.Scope scope, String query, String category, int page, int size) {
    read(scope);
    if (page < 0 || page > 100000 || size < 1 || size > 48)
      throw BusinessException.invalid("Revisa la página solicitada.");
    String q = Values.optional(query, 100);
    q = q == null ? "" : q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    boolean manage = access.canManageSharedCatalog(scope.userId());
    String where =
        " WHERE p.archivado_at IS NULL AND (? OR (ps.producto_id IS NOT NULL AND (? OR (p.activo AND ps.activo AND c.activo)))) AND (p.nombre ILIKE ? OR p.codigo ILIKE ?)";
    var args =
        new ArrayList<Object>(
            List.of(
                scope.branchId(),
                manage,
                scope.has("GESTIONAR_PRECIOS"),
                "%" + q + "%",
                "%" + q + "%"));
    if (category != null && !category.isBlank()) {
      where += " AND p.categoria_id=?";
      args.add(Values.id(category));
    }
    long total =
        jdbc.queryForObject(
            "SELECT count(*) FROM productos p JOIN categorias_producto c ON c.id=p.categoria_id LEFT JOIN productos_sucursal ps ON ps.producto_id=p.id AND ps.sucursal_id=?"
                + where,
            Long.class,
            args.toArray());
    args.add(size);
    args.add((long) page * size);
    var items =
        jdbc.query(
            SELECT + where + " ORDER BY c.orden_menu,p.nombre,p.id LIMIT ? OFFSET ?",
            this::product,
            args.toArray());
    return new Page(items, page, size, total, manage, scope.has("GESTIONAR_PRECIOS"));
  }

  public Product get(CurrentAccess.Scope scope, long id) {
    read(scope);
    boolean manage = access.canManageSharedCatalog(scope.userId());
    var result =
        jdbc.query(
            SELECT
                + " WHERE p.archivado_at IS NULL AND p.id=? AND (? OR (ps.producto_id IS NOT NULL AND (? OR (p.activo AND ps.activo AND c.activo))))",
            this::product,
            scope.branchId(),
            id,
            manage,
            scope.has("GESTIONAR_PRECIOS"));
    if (result.isEmpty()) throw BusinessException.missing();
    return result.getFirst();
  }

  public record CreationState(long id, boolean archived) {}

  public CreationState creation(CurrentAccess.Scope s, String code) {
    read(s);
    access.requireSharedCatalog(s.userId());
    String value = Values.text(code, 40, "Código del producto").toUpperCase(Locale.ROOT);
    var rows =
        jdbc.query(
            "SELECT id,archivado_at IS NOT NULL FROM productos WHERE codigo=?",
            (r, n) -> new CreationState(r.getLong(1), r.getBoolean(2)),
            value);
    if (rows.isEmpty()) throw BusinessException.missing();
    return rows.getFirst();
  }

  public List<Category> categories(CurrentAccess.Scope scope) {
    read(scope);
    return jdbc.query(
        "SELECT id,nombre FROM categorias_producto WHERE activo ORDER BY orden_menu,nombre,id",
        (rs, n) -> new Category(rs.getLong(1), rs.getString(2)));
  }

  @Transactional
  public Category category(CurrentAccess.Scope scope, CategoryInput input) {
    manage(scope);
    String name = Values.text(input.name(), 100, "Nombre de categoría");
    long id =
        jdbc.queryForObject(
            "INSERT INTO categorias_producto(codigo,nombre) VALUES(?,?) RETURNING id",
            Long.class,
            "CAT-" + UUID.randomUUID().toString().substring(0, 12),
            name);
    return new Category(id, name);
  }

  private void validCategory(String id) {
    if (jdbc.queryForList(
            "SELECT id FROM categorias_producto WHERE id=? AND activo FOR SHARE",
            Long.class,
            Values.id(id))
        .isEmpty()) throw BusinessException.invalid("Elige una categoría activa.");
  }

  @Transactional
  public Product create(CurrentAccess.Scope scope, CreateProduct input) {
    manage(scope);
    access.require(scope.userId(), scope.branchId(), "GESTIONAR_PRECIOS");
    if (input == null) throw BusinessException.invalid("Completa el producto.");
    String saleMode = input.saleMode() == null ? "RECETA" : input.saleMode();
    if (!Set.of("RECETA", "DIRECTA").contains(saleMode)
        || (saleMode.equals("RECETA") && input.direct() != null)
        || (saleMode.equals("DIRECTA") && input.direct() == null))
      throw BusinessException.invalid("Elige si el producto lleva receta o se vende por unidad.");
    CatalogRules.product(input.product());
    validCategory(input.product().categoryId());
    var p = input.product();
    String code = Values.optional(p.code(), 40);
    if (code == null) code = "P-" + UUID.randomUUID().toString().substring(0, 12);
    var price = Values.decimal(input.price(), 12, 2, false, "Precio");
    long id =
        jdbc.queryForObject(
            "INSERT INTO productos(categoria_id,codigo,nombre,descripcion,activo) VALUES(?,?,?,?,?) RETURNING id",
            Long.class,
            Values.id(p.categoryId()),
            code.toUpperCase(Locale.ROOT),
            p.name().strip(),
            Values.optional(p.description(), 2000),
            p.active());
    jdbc.update(
        "INSERT INTO productos_sucursal(sucursal_id,producto_id,precio_venta) VALUES(?,?,?)",
        scope.branchId(),
        id,
        price);
    if (saleMode.equals("DIRECTA")) {
      var direct = input.direct();
      long ingredient;
      if (direct.ingredientId() == null || direct.ingredientId().isBlank())
        ingredient =
            directInventory.createUnitItem(
                scope,
                p.name().strip(),
                direct.nature() == null ? "BEBIDA" : direct.nature(),
                direct.initialQuantity(),
                direct.unitCost(),
                direct.costKnown(),
                direct.stockControl());
      else {
        if (direct.initialQuantity() != null && !direct.initialQuantity().isBlank())
          throw BusinessException.invalid(
              "Las existencias vinculadas se reponen desde compras o inventario.");
        ingredient = Values.id(direct.ingredientId());
      }
      var current = get(scope, id);
      return saleSetup(
          scope,
          id,
          new SaleSetup("DIRECTA", Long.toString(ingredient), "1", current.revision(), null));
    }
    return get(scope, id);
  }

  @Transactional
  public void archive(CurrentAccess.Scope s, long id, Instant revision) {
    manage(s);
    if (revision == null) throw BusinessException.invalid("Vuelve a abrir el producto.");
    var rows =
        jdbc.queryForList(
            "SELECT archivado_at,updated_at FROM productos WHERE id=? FOR UPDATE", id);
    if (rows.isEmpty()) throw BusinessException.missing();
    var row = rows.getFirst();
    if (row.get("archivado_at") != null) return;
    if (!((java.sql.Timestamp) row.get("updated_at")).toInstant().equals(revision))
      throw BusinessException.conflict();
    jdbc.update(
        "UPDATE productos SET activo=false,archivado_at=clock_timestamp(),archivado_por=? WHERE id=?",
        s.userId(),
        id);
  }

  @Transactional
  public Product update(CurrentAccess.Scope scope, long id, ProductInput input) {
    manage(scope);
    CatalogRules.product(input);
    validCategory(input.categoryId());
    lockProduct(id);
    var old = get(scope, id);
    if (!Objects.equals(old.revision(), input.revision())) throw BusinessException.conflict();
    String code = Values.text(input.code(), 40, "Código").toUpperCase(Locale.ROOT);
    jdbc.update(
        "UPDATE productos SET categoria_id=?,codigo=?,nombre=?,descripcion=?,activo=? WHERE id=?",
        Values.id(input.categoryId()),
        code,
        input.name().strip(),
        Values.optional(input.description(), 2000),
        input.active(),
        id);
    return get(scope, id);
  }

  @Transactional
  public Product price(CurrentAccess.Scope scope, long id, PriceInput input) {
    read(scope);
    access.require(scope.userId(), scope.branchId(), "GESTIONAR_PRECIOS");
    context(scope.userId());
    if (input.offered() == null)
      throw BusinessException.invalid("Indica si se ofrecerá el producto en este local.");
    lockProduct(id);
    // Solo un gestor del catalogo global puede ofrecer un producto aun no configurado.
    var rows =
        jdbc.query(
            "SELECT updated_at FROM productos_sucursal WHERE producto_id=? AND sucursal_id=?",
            (rs, n) -> rs.getTimestamp(1).toInstant(),
            id,
            scope.branchId());
    if (rows.isEmpty()) {
      access.requireSharedCatalog(scope.userId());
      if (input.revision() != null) throw BusinessException.conflict();
    } else if (!Objects.equals(rows.getFirst(), input.revision()))
      throw BusinessException.conflict();
    BigDecimal price = Values.decimal(input.price(), 12, 2, false, "Precio");
    jdbc.update(
        "INSERT INTO productos_sucursal(sucursal_id,producto_id,precio_venta,activo) VALUES(?,?,?,?) ON CONFLICT(sucursal_id,producto_id) DO UPDATE SET precio_venta=excluded.precio_venta,activo=excluded.activo,precio_variable=false,precio_minimo=null,precio_maximo=null,precios_rapidos='[]'::jsonb",
        scope.branchId(),
        id,
        price,
        input.offered());
    // Un permiso de precios no autoriza a consultar productos ajenos a la sucursal.
    var result = jdbc.query(SELECT + " WHERE p.id=?", this::product, scope.branchId(), id);
    return result.getFirst();
  }

  @Transactional
  public Product photo(CurrentAccess.Scope scope, long id, byte[] upload, Instant revision) {
    manage(scope);
    lockProduct(id);
    var p = get(scope, id);
    if (!Objects.equals(revision, p.revision())) throw BusinessException.conflict();
    String next = upload == null ? null : photos.save(upload);
    jdbc.update("UPDATE productos SET imagen_url=? WHERE id=?", next, id);
    photos.discardUnused(p.imageUrl());
    return get(scope, id);
  }

  public List<Recipe> recipes(CurrentAccess.Scope scope, long productId) {
    return recipes(scope, productId, Integer.MAX_VALUE);
  }

  public List<Recipe> recipes(CurrentAccess.Scope scope, long productId, int beforeVersion) {
    read(scope);
    access.requireSharedCatalog(scope.userId());
    get(scope, productId);
    if (beforeVersion < 1) throw BusinessException.invalid("Revisa la página de versiones.");
    var headers =
        jdbc.query(
            "SELECT id,version,estado,revision,descripcion FROM recetas WHERE producto_id=? AND NOT EXISTS(SELECT 1 FROM recetas_archivadas a WHERE a.receta_id=recetas.id) AND version<? ORDER BY version DESC LIMIT 20",
            (rs, n) ->
                new Recipe(
                    rs.getLong(1),
                    rs.getInt(2),
                    rs.getString(3),
                    rs.getLong(4),
                    rs.getString(5),
                    List.of()),
            productId,
            beforeVersion);
    if (headers.isEmpty()) return List.of();
    // Una sola consulta de ingredientes por pagina, evitando una consulta por version.
    var grouped = new HashMap<Long, List<Line>>();
    var args = new ArrayList<Object>();
    args.add(scope.branchId());
    for (var header : headers) args.add(header.id());
    String placeholders = String.join(",", Collections.nCopies(headers.size(), "?"));
    jdbc.query(
        """
      SELECT re.*,i.nombre,i.naturaleza,i.activo,u.simbolo,
       NOT coalesce(inv.costo_confirmado,inv.costo_unitario_promedio>0,false) costo_pendiente
      FROM recetas_escandallo re JOIN insumos i ON i.id=re.insumo_id
      JOIN unidades_medida u ON u.id=i.unidad_medida_id
      LEFT JOIN inventario_sucursal inv ON inv.insumo_id=i.id AND inv.sucursal_id=?
      WHERE re.receta_id IN (
      """
            + placeholders
            + ") ORDER BY re.receta_id,re.id",
        (org.springframework.jdbc.core.RowCallbackHandler)
            rs ->
                grouped
                    .computeIfAbsent(rs.getLong("receta_id"), ignored -> new ArrayList<>())
                    .add(line(rs)),
        args.toArray());
    return headers.stream()
        .map(
            r ->
                new Recipe(
                    r.id(),
                    r.version(),
                    r.state(),
                    r.revision(),
                    r.description(),
                    grouped.getOrDefault(r.id(), List.of())))
        .toList();
  }

  private Line line(ResultSet rs) throws SQLException {
    return new Line(
        rs.getLong("insumo_id"),
        rs.getString("nombre"),
        rs.getString("simbolo"),
        rs.getString("naturaleza"),
        rs.getBoolean("activo"),
        rs.getBigDecimal("cantidad_neta"),
        rs.getBigDecimal("porcentaje_merma_esperada"),
        rs.getBigDecimal("cantidad_bruta"),
        rs.getString("aplica_modalidad"),
        rs.getBoolean("costo_pendiente"));
  }

  private Recipe recipe(
      CurrentAccess.Scope scope,
      long id,
      int version,
      String state,
      long revision,
      String description) {
    var lines =
        jdbc.query(
            """
      SELECT re.*,i.nombre,i.naturaleza,i.activo,u.simbolo,
       NOT coalesce(inv.costo_confirmado,inv.costo_unitario_promedio>0,false) costo_pendiente
      FROM recetas_escandallo re JOIN insumos i ON i.id=re.insumo_id
      JOIN unidades_medida u ON u.id=i.unidad_medida_id
      LEFT JOIN inventario_sucursal inv ON inv.insumo_id=i.id AND inv.sucursal_id=?
      WHERE re.receta_id=? ORDER BY re.id
      """,
            (rs, n) ->
                new Line(
                    rs.getLong("insumo_id"),
                    rs.getString("nombre"),
                    rs.getString("simbolo"),
                    rs.getString("naturaleza"),
                    rs.getBoolean("activo"),
                    rs.getBigDecimal("cantidad_neta"),
                    rs.getBigDecimal("porcentaje_merma_esperada"),
                    rs.getBigDecimal("cantidad_bruta"),
                    rs.getString("aplica_modalidad"),
                    rs.getBoolean("costo_pendiente")),
            scope.branchId(),
            id);
    return new Recipe(id, version, state, revision, description, lines);
  }

  private Recipe recipe(CurrentAccess.Scope scope, long productId, long id) {
    var rows =
        jdbc.query(
            "SELECT id,version,estado,revision,descripcion FROM recetas WHERE producto_id=? AND id=?",
            (rs, n) ->
                recipe(
                    scope,
                    rs.getLong(1),
                    rs.getInt(2),
                    rs.getString(3),
                    rs.getLong(4),
                    rs.getString(5)),
            productId,
            id);
    if (rows.isEmpty()) throw BusinessException.missing();
    return rows.getFirst();
  }

  @Transactional
  public Recipe draft(CurrentAccess.Scope scope, long productId) {
    manage(scope);
    lockProduct(productId);
    requireRecipeMode(productId);
    var draft =
        jdbc.queryForList(
            "SELECT id FROM recetas WHERE producto_id=? AND estado='BORRADOR' ORDER BY version DESC LIMIT 1",
            Long.class,
            productId);
    if (!draft.isEmpty()) return recipe(scope, productId, draft.getFirst());
    long id =
        jdbc.queryForObject(
            "INSERT INTO recetas(producto_id,version,descripcion) SELECT ?,coalesce(max(version),0)+1,'Nueva versión' FROM recetas WHERE producto_id=? RETURNING id",
            Long.class,
            productId,
            productId);
    jdbc.update(
        """
      INSERT INTO recetas_escandallo(receta_id,insumo_id,cantidad_neta,porcentaje_merma_esperada,aplica_modalidad)
      SELECT ?,re.insumo_id,re.cantidad_neta,re.porcentaje_merma_esperada,re.aplica_modalidad
      FROM recetas_escandallo re JOIN recetas r ON r.id=re.receta_id
      WHERE r.producto_id=? AND r.estado='PUBLICADA'
      """,
        id,
        productId);
    return recipe(scope, productId, id);
  }

  @Transactional
  public Recipe copyRecipe(CurrentAccess.Scope scope, long productId, long sourceId) {
    manage(scope);
    lockProduct(productId);
    requireRecipeMode(productId);
    var source = recipe(scope, productId, sourceId);
    if (Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS(SELECT 1 FROM recetas_archivadas WHERE receta_id=?)",
            Boolean.class,
            sourceId))) throw BusinessException.missing();
    if (source.state().equals("BORRADOR")) return source;
    if (Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS(SELECT 1 FROM recetas WHERE producto_id=? AND estado='BORRADOR')",
            Boolean.class,
            productId)))
      throw BusinessException.invalid(
          "Ya tienes un borrador. Guárdalo, publícalo o elimínalo desde Versiones guardadas antes de editar otra versión.");
    long id =
        jdbc.queryForObject(
            "INSERT INTO recetas(producto_id,version,descripcion) SELECT ?,coalesce(max(version),0)+1,? FROM recetas WHERE producto_id=? RETURNING id",
            Long.class,
            productId,
            "Edición de versión " + source.version(),
            productId);
    jdbc.update(
        "INSERT INTO recetas_escandallo(receta_id,insumo_id,cantidad_neta,porcentaje_merma_esperada,aplica_modalidad) SELECT ?,insumo_id,cantidad_neta,porcentaje_merma_esperada,aplica_modalidad FROM recetas_escandallo WHERE receta_id=?",
        id,
        sourceId);
    return recipe(scope, productId, id);
  }

  @Transactional
  public void archiveRecipe(CurrentAccess.Scope scope, long productId, long id, String revision) {
    manage(scope);
    lockProduct(productId);
    requireRecipeMode(productId);
    var current = recipe(scope, productId, id);
    if (current.revision() != CatalogRules.revision(revision)) throw BusinessException.conflict();
    if (current.state().equals("PUBLICADA"))
      throw BusinessException.invalid(
          "Esta receta está en uso. Publica su reemplazo antes de eliminar esta versión.");
    if (current.state().equals("BORRADOR")) removeDraft(scope, productId, id, revision);
    jdbc.update(
        "INSERT INTO recetas_archivadas(receta_id,usuario_id) VALUES(?,?) ON CONFLICT DO NOTHING",
        id,
        scope.userId());
  }

  private Recipe editable(CurrentAccess.Scope scope, long productId, long id, long revision) {
    lockProduct(productId);
    requireRecipeMode(productId);
    if (jdbc.queryForList(
            "SELECT id FROM recetas WHERE producto_id=? AND id=? FOR UPDATE",
            Long.class,
            productId,
            id)
        .isEmpty()) throw BusinessException.missing();
    var current = recipe(scope, productId, id);
    if (!current.state().equals("BORRADOR"))
      throw BusinessException.invalid(
          "Esta receta ya está publicada. Crea una nueva versión para cambiarla.");
    if (current.revision() != revision) throw BusinessException.conflict();
    return current;
  }

  private void validIngredient(LineInput line) {
    var units =
        jdbc.queryForList(
            "SELECT u.permite_decimales FROM insumos i JOIN unidades_medida u ON u.id=i.unidad_medida_id WHERE i.id=? AND i.activo FOR SHARE OF i,u",
            Boolean.class,
            Values.id(line.ingredientId()));
    if (units.isEmpty())
      throw BusinessException.invalid(
          "La receta incluye un ingrediente desactivado o inexistente.");
    if (!units.getFirst() && new BigDecimal(line.quantity()).stripTrailingZeros().scale() > 0)
      throw BusinessException.invalid(
          "La unidad de ese ingrediente solo admite cantidades enteras.");
  }

  private void requireRecipeMode(long id) {
    if ("DIRECTA"
        .equals(
            jdbc.queryForObject("SELECT tipo_venta FROM productos WHERE id=?", String.class, id)))
      throw BusinessException.invalid(
          "Este producto se vende por unidad. Cambia su vínculo en «Cómo se descuenta del inventario».");
  }

  @Transactional
  public Recipe save(CurrentAccess.Scope scope, long productId, long id, RecipeInput input) {
    manage(scope);
    CatalogRules.recipe(input);
    editable(scope, productId, id, CatalogRules.revision(input.revision()));
    for (var line : input.lines()) validIngredient(line);
    jdbc.update("DELETE FROM recetas_escandallo WHERE receta_id=?", id);
    for (var line : input.lines())
      jdbc.update(
          "INSERT INTO recetas_escandallo(receta_id,insumo_id,cantidad_neta,porcentaje_merma_esperada,aplica_modalidad) VALUES(?,?,?,?,?)",
          id,
          Values.id(line.ingredientId()),
          new BigDecimal(line.quantity()),
          new BigDecimal(line.waste()),
          line.modality());
    jdbc.update(
        "UPDATE recetas SET descripcion=?,revision=revision+1 WHERE id=?",
        Values.optional(input.description(), 2000),
        id);
    return recipe(scope, productId, id);
  }

  @Transactional
  public Recipe publish(CurrentAccess.Scope scope, long productId, long id, PublishInput input) {
    manage(scope);
    var draft = editable(scope, productId, id, CatalogRules.revision(input.revision()));
    if (draft.lines().isEmpty())
      throw BusinessException.invalid("Agrega al menos un ingrediente antes de publicar.");
    for (var line :
        draft.lines().stream().sorted(Comparator.comparingLong(l -> l.ingredientId())).toList())
      if (jdbc.queryForList(
              "SELECT id FROM insumos WHERE id=? AND activo FOR SHARE",
              Long.class,
              line.ingredientId())
          .isEmpty())
        throw BusinessException.invalid("Revisa los ingredientes desactivados antes de publicar.");
    if (draft.lines().stream().anyMatch(l -> !l.ingredientActive()))
      throw BusinessException.invalid("Revisa los ingredientes desactivados antes de publicar.");
    jdbc.update(
        "UPDATE recetas SET estado='RETIRADA' WHERE producto_id=? AND estado='PUBLICADA'",
        productId);
    jdbc.update("UPDATE recetas SET estado='PUBLICADA',revision=revision+1 WHERE id=?", id);
    return recipe(scope, productId, id);
  }

  @Transactional
  public void removeCategory(CurrentAccess.Scope scope, long id) {
    manage(scope);
    if (jdbc.queryForList(
            "SELECT id FROM categorias_producto WHERE id=? FOR UPDATE", Long.class, id)
        .isEmpty()) throw BusinessException.missing();
    if (Boolean.TRUE.equals(
        jdbc.queryForObject(
            "SELECT EXISTS(SELECT 1 FROM productos WHERE categoria_id=? AND archivado_at IS NULL)",
            Boolean.class,
            id)))
      throw new BusinessException(
          BusinessException.Kind.CONFLICT,
          "Esta categoría todavía tiene productos registrados. Elimínalos del catálogo o cámbialos de categoría antes de continuar.");
    boolean historical =
        Boolean.TRUE.equals(
            jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM productos WHERE categoria_id=?)", Boolean.class, id));
    if (historical) {
      jdbc.update(
          "INSERT INTO registro_eventos_auditoria(usuario_id,tabla_afectada,registro_id,accion,datos_anteriores,datos_nuevos) SELECT ?,'categorias_producto',id::text,'UPDATE',jsonb_build_object('nombre',nombre,'activo',activo),jsonb_build_object('nombre',nombre,'activo',false) FROM categorias_producto WHERE id=? AND activo",
          scope.userId(),
          id);
      jdbc.update("UPDATE categorias_producto SET activo=false WHERE id=? AND activo", id);
      return;
    }
    jdbc.update(
        "INSERT INTO registro_eventos_auditoria(usuario_id,tabla_afectada,registro_id,accion,datos_anteriores) SELECT ?,'categorias_producto',id::text,'DELETE',jsonb_build_object('nombre',nombre) FROM categorias_producto WHERE id=?",
        scope.userId(),
        id);
    jdbc.update("DELETE FROM categorias_producto WHERE id=?", id);
  }

  @Transactional
  public void removeDraft(CurrentAccess.Scope scope, long productId, long id, String revision) {
    manage(scope);
    editable(scope, productId, id, CatalogRules.revision(revision));
    jdbc.update("UPDATE recetas SET estado='RETIRADA',revision=revision+1 WHERE id=?", id);
  }

  @Transactional
  public Product saleSetup(CurrentAccess.Scope s, long id, SaleSetup input) {
    if (input == null) throw BusinessException.invalid("Completa la forma de venta.");
    long user = s.userId();
    access.requireSharedCatalog(user);
    access.require(user, s.branchId(), "GESTIONAR_CATALOGO");
    lockProduct(id);
    var old = get(s, id);
    if (!Objects.equals(old.revision(), input.revision())
        || !Objects.equals(
            old.publishedRecipeId(),
            input.publishedRecipeId() == null ? null : Values.id(input.publishedRecipeId())))
      throw BusinessException.conflict();
    if (input.mode() == null || !Set.of("DIRECTA", "RECETA").contains(input.mode()))
      throw BusinessException.invalid("Elige cómo se descuenta este producto.");
    jdbc.queryForObject(
        "SELECT set_config('spiedo.usuario_id',?,true)", String.class, Long.toString(user));
    if (input.mode().equals("DIRECTA")) {
      long ingredient = Values.id(input.ingredientId());
      BigDecimal quantity =
          Values.decimal(input.quantity(), 16, 6, true, "Cantidad por unidad vendida");
      var units =
          jdbc.queryForList(
              "SELECT u.permite_decimales FROM insumos i JOIN unidades_medida u ON u.id=i.unidad_medida_id WHERE i.id=? AND i.activo FOR SHARE OF i,u",
              Boolean.class,
              ingredient);
      if (units.isEmpty() || !units.getFirst() && quantity.stripTrailingZeros().scale() > 0)
        throw BusinessException.invalid(
            "Selecciona una existencia activa y una cantidad válida. Revisa el ingrediente y la cantidad.");
      long recipe =
          jdbc.queryForObject(
              "INSERT INTO recetas(producto_id,version,descripcion) SELECT ?,coalesce(max(version),0)+1,'Vínculo de venta por unidad' FROM recetas WHERE producto_id=? RETURNING id",
              Long.class,
              id,
              id);
      jdbc.update(
          "INSERT INTO recetas_escandallo(receta_id,insumo_id,cantidad_neta,aplica_modalidad) VALUES(?,?,?,'TODAS')",
          recipe,
          ingredient,
          quantity);
      jdbc.update(
          "UPDATE recetas SET estado='RETIRADA' WHERE producto_id=? AND estado='PUBLICADA'", id);
      jdbc.update("UPDATE recetas SET estado='PUBLICADA',revision=revision+1 WHERE id=?", recipe);
    } else if (old.saleMode().equals("DIRECTA")) {
      jdbc.update(
          "UPDATE recetas SET estado='RETIRADA' WHERE producto_id=? AND estado='PUBLICADA'", id);
    }
    jdbc.update("UPDATE productos SET tipo_venta=? WHERE id=?", input.mode(), id);
    jdbc.update(
        "INSERT INTO registro_eventos_auditoria(usuario_id,tabla_afectada,registro_id,accion,datos_nuevos) VALUES(?,'productos',?,'UPDATE',jsonb_build_object('tipoVenta',?::text))",
        user,
        Long.toString(id),
        input.mode());
    return get(s, id);
  }
}
