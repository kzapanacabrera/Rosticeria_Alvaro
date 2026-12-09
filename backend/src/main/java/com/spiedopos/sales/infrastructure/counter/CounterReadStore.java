package com.spiedopos.sales.infrastructure.counter;

import com.spiedopos.cash.api.CounterCash;
import com.spiedopos.platform.api.*;
import com.spiedopos.sales.application.counter.CounterRules;
import com.spiedopos.sales.domain.counter.CounterData.*;
import java.math.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class CounterReadStore {
  private final JdbcTemplate jdbc;
  private final CounterCash cash;

  public CounterReadStore(JdbcTemplate jdbc, CounterCash cash) {
    this.jdbc = jdbc;
    this.cash = cash;
  }

  public List<Branch> branches() {
    return jdbc.query(
        "SELECT s.id,s.nombre,e.nombre_comercial FROM sucursales s JOIN empresa e ON e.id=s.empresa_id WHERE s.activa AND e.activo ORDER BY s.nombre,s.id LIMIT 100",
        (rs, n) -> new Branch(rs.getLong(1), rs.getString(2), rs.getString(3)));
  }

  public Branch branch(long id) {
    var rows =
        jdbc.query(
            "SELECT s.id,s.nombre,e.nombre_comercial FROM sucursales s JOIN empresa e ON e.id=s.empresa_id WHERE s.id=? AND s.activa AND e.activo",
            (rs, n) -> new Branch(rs.getLong(1), rs.getString(2), rs.getString(3)),
            id);
    if (rows.isEmpty()) throw BusinessException.missing();
    return rows.getFirst();
  }

  public Context context(long branchId) {
    var branch = branch(branchId);
    var turn = cash.current(branchId);
    return new Context(
        branch,
        turn == null ? null : new PublicTurn(turn.id(), turn.openedAt()),
        jdbc.query(
            "SELECT id,nombre,tipo_agrupacion FROM formas_pago WHERE activo ORDER BY CASE tipo_agrupacion WHEN 'EFECTIVO' THEN 0 WHEN 'QR' THEN 1 ELSE 2 END,id",
            (rs, n) -> new Method(rs.getLong(1), rs.getString(2), rs.getString(3))));
  }

  public Menu menu(
      long branchId, String query, String category, String modality, int page, int size) {
    return menu(branchId, query, category, modality, page, size, null);
  }

  public Menu menu(
      long branchId,
      String query,
      String category,
      String modality,
      int page,
      int size,
      Long productId) {
    branch(branchId);
    CounterRules.modality(modality);
    if (page < 0 || page > 100000 || size < 1 || size > 48)
      throw BusinessException.invalid("Revisa la página solicitada.");
    String q = Values.optional(query, 100);
    String cat = Values.optional(category, 100);
    q = q == null ? "" : q.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    String like = "%" + q + "%";
    String from =
        """
        FROM productos p JOIN productos_sucursal ps ON ps.producto_id=p.id
        JOIN categorias_producto c ON c.id=p.categoria_id
        LEFT JOIN recetas r ON r.producto_id=p.id AND r.estado='PUBLICADA'
        WHERE ps.sucursal_id=? AND ps.activo AND p.activo AND c.activo
        AND (p.nombre ILIKE ? OR p.codigo ILIKE ?) AND (?::text IS NULL OR c.nombre=?) AND (?::bigint IS NULL OR p.id=?)
        """;
    String available =
        """
        ps.precio_venta>0
        AND NOT EXISTS(
          SELECT 1 FROM (SELECT re.insumo_id,sum(re.cantidad_bruta) cantidad FROM recetas_escandallo re
           WHERE re.receta_id=r.id AND re.aplica_modalidad IN ('TODAS',?) GROUP BY re.insumo_id) req
          JOIN insumos i ON i.id=req.insumo_id
          LEFT JOIN inventario_sucursal inv ON inv.sucursal_id=ps.sucursal_id AND inv.insumo_id=req.insumo_id
          WHERE i.control_stock='AUTOMATICO' AND (NOT i.activo OR (coalesce(inv.stock_actual,0)<req.cantidad AND NOT EXISTS(
            SELECT 1 FROM producto_modificadores pm JOIN modificadores m ON m.id=pm.modificador_id
            JOIN productos pp ON pp.id=pm.producto_id AND pp.pedir_opciones
            LEFT JOIN producto_grupos_opciones g ON g.id=pm.grupo_opcion_id
            WHERE pm.producto_id=p.id AND pm.activo AND m.activo AND pm.es_preferencia_mostrador
            AND (g.id IS NULL OR g.activo) AND pm.insumo_omitido_id=req.insumo_id AND pm.modo_consumo IN ('OMITIR','SUSTITUIR')
            AND NOT EXISTS(SELECT 1 FROM modificador_insumos mi JOIN insumos ii ON ii.id=mi.insumo_id LEFT JOIN inventario_sucursal iv ON iv.insumo_id=mi.insumo_id AND iv.sucursal_id=ps.sucursal_id WHERE mi.modificador_id=pm.modificador_id AND ii.control_stock='AUTOMATICO' AND (NOT ii.activo OR coalesce(iv.stock_actual,0)<mi.cantidad_delta))))))
        """;
    var items =
        jdbc.query(
            "SELECT p.id,p.nombre,c.nombre categoria,p.imagen_url,ps.precio_venta,r.id receta,("
                + available
                + ") disponible "
                + from
                + " ORDER BY c.orden_menu,c.id,p.nombre,p.id LIMIT ? OFFSET ?",
            (rs, n) -> {
              boolean ok = rs.getBoolean("disponible");
              String reason =
                  ok
                      ? null
                      : rs.getBigDecimal("precio_venta").signum() <= 0
                          ? "Falta fijar el precio"
                          : "Faltan existencias";
              return new MenuProduct(
                  rs.getLong("id"),
                  rs.getString("nombre"),
                  rs.getString("categoria"),
                  photoUrl(branchId, rs.getString("imagen_url")),
                  rs.getBigDecimal("precio_venta"),
                  ok,
                  reason);
            },
            modality,
            branchId,
            like,
            like,
            cat,
            cat,
            productId,
            productId,
            size,
            (long) page * size);
    long total =
        jdbc.queryForObject(
            "SELECT count(*) " + from,
            Long.class,
            branchId,
            like,
            like,
            cat,
            cat,
            productId,
            productId);
    var categories =
        jdbc.queryForList(
            "SELECT DISTINCT c.nombre FROM categorias_producto c JOIN productos p ON p.categoria_id=c.id JOIN productos_sucursal ps ON ps.producto_id=p.id WHERE c.activo AND p.activo AND ps.activo AND ps.sucursal_id=? ORDER BY c.nombre LIMIT 100",
            String.class,
            branchId);
    var choices = optionRows(items.stream().map(MenuProduct::id).toList(), false);
    var configurations = configurations(branchId, items.stream().map(MenuProduct::id).toList());
    var enriched =
        items.stream()
            .map(
                p ->
                    new MenuProduct(
                        p.id(),
                        p.name(),
                        p.category(),
                        p.imageUrl(),
                        p.price(),
                        p.available()
                            && completeConfiguration(
                                configurations.get(p.id()).choices(),
                                choices.getOrDefault(p.id(), List.of())),
                        !completeConfiguration(
                                configurations.get(p.id()).choices(),
                                choices.getOrDefault(p.id(), List.of()))
                            ? "Falta configurar las opciones del pedido"
                            : p.unavailableReason(),
                        choices.getOrDefault(p.id(), List.of()).stream()
                            .map(OptionRow::option)
                            .toList(),
                        configurations.get(p.id()).pricing(),
                        configurations.get(p.id()).choices()))
            .toList();
    return new Menu(enriched, page, size, total, categories);
  }

  public static String photoUrl(long branchId, String reference) {
    return reference != null && reference.startsWith("/api/v1/photos/")
        ? reference.replace("/api/v1/photos/", "/api/v1/counter/" + branchId + "/photos/")
        : null;
  }

  private record OptionRow(Option option, String mode, Long omitted) {}

  private Map<Long, List<OptionRow>> optionRows(List<Long> products, boolean lock) {
    if (products.isEmpty()) return Map.of();
    String marks = String.join(",", Collections.nCopies(products.size(), "?"));
    var grouped = new HashMap<Long, List<OptionRow>>();
    jdbc.query(
        "SELECT pm.producto_id,pm.modificador_id,m.nombre,pm.grupo_exclusion,pm.modo_consumo,pm.insumo_omitido_id,pm.grupo_opcion_id,g.nombre FROM producto_modificadores pm JOIN productos p ON p.id=pm.producto_id JOIN modificadores m ON m.id=pm.modificador_id LEFT JOIN producto_grupos_opciones g ON g.id=pm.grupo_opcion_id WHERE pm.producto_id IN ("
            + marks
            + ") AND p.pedir_opciones AND (g.id IS NULL OR g.activo) AND pm.activo AND m.activo AND pm.es_preferencia_mostrador AND NOT EXISTS(SELECT 1 FROM modificador_insumos mi JOIN insumos i ON i.id=mi.insumo_id WHERE mi.modificador_id=m.id AND NOT i.activo) ORDER BY pm.producto_id,m.nombre,m.id"
            + (lock ? " FOR SHARE OF pm,m" : ""),
        (org.springframework.jdbc.core.RowCallbackHandler)
            rs ->
                grouped
                    .computeIfAbsent(rs.getLong(1), k -> new ArrayList<>())
                    .add(
                        new OptionRow(
                            new Option(
                                rs.getLong(2),
                                rs.getString(3),
                                rs.getString(4),
                                rs.getObject(7, Long.class),
                                rs.getString(8)),
                            rs.getString(5),
                            rs.getObject(6, Long.class))),
        products.toArray());
    return grouped;
  }

  private record Configuration(Pricing pricing, Choices choices) {}

  private boolean completeConfiguration(Choices choices, List<OptionRow> options) {
    return !choices.enabled()
        || choices.groups().stream()
            .allMatch(
                g ->
                    options.stream()
                            .filter(o -> Objects.equals(o.option().groupId(), g.id()))
                            .count()
                        >= g.minimum());
  }

  private Map<Long, Configuration> configurations(long branch, List<Long> products) {
    if (products.isEmpty()) return Map.of();
    String marks = String.join(",", Collections.nCopies(products.size(), "?"));
    var groups = new HashMap<Long, List<ChoiceGroup>>();
    jdbc.query(
        "SELECT producto_id,id,nombre,minimo,maximo FROM producto_grupos_opciones WHERE activo AND producto_id IN ("
            + marks
            + ") ORDER BY id",
        (org.springframework.jdbc.core.RowCallbackHandler)
            r ->
                groups
                    .computeIfAbsent(r.getLong(1), k -> new ArrayList<>())
                    .add(new ChoiceGroup(r.getLong(2), r.getString(3), r.getInt(4), r.getInt(5))),
        products.toArray());
    var result = new HashMap<Long, Configuration>();
    var args = new ArrayList<Object>(products);
    args.add(branch);
    jdbc.query(
        "SELECT p.id,p.pedir_opciones,p.version_opciones,ps.precio_variable,ps.precio_minimo,ps.precio_maximo,ps.precios_rapidos::text,ps.revision_precio FROM productos p JOIN productos_sucursal ps ON ps.producto_id=p.id WHERE p.id IN ("
            + marks
            + ") AND ps.sucursal_id=? ORDER BY p.id",
        (org.springframework.jdbc.core.RowCallbackHandler)
            r -> {
              var quick = new ArrayList<BigDecimal>();
              try {
                for (var v :
                    new com.fasterxml.jackson.databind.ObjectMapper().readTree(r.getString(7)))
                  quick.add(new BigDecimal(v.asText()));
              } catch (Exception e) {
                throw new IllegalStateException("Precios configurados inválidos", e);
              }
              result.put(
                  r.getLong(1),
                  new Configuration(
                      new Pricing(
                          r.getBoolean(4),
                          r.getBigDecimal(5),
                          r.getBigDecimal(6),
                          List.copyOf(quick),
                          r.getLong(8)),
                      new Choices(
                          r.getBoolean(2),
                          r.getLong(3),
                          List.copyOf(groups.getOrDefault(r.getLong(1), List.of())))));
            },
        args.toArray());
    return result;
  }

  private record Base(long id, String name, BigDecimal price, Long recipe) {}

  public Quote quote(long branchId, String modality, List<LineInput> lines, boolean lock) {
    branch(branchId);
    CounterRules.modality(modality);
    CounterRules.lines(lines);
    var products = lines.stream().map(l -> Values.id(l.productId())).distinct().sorted().toList();
    String marks = String.join(",", Collections.nCopies(products.size(), "?"));
    var args = new ArrayList<Object>(products);
    args.add(branchId);

    var bases =
        jdbc.query(
            """
        SELECT p.id,p.nombre,ps.precio_venta,r.id receta_id FROM productos p
        JOIN productos_sucursal ps ON ps.producto_id=p.id JOIN categorias_producto c ON c.id=p.categoria_id
        LEFT JOIN recetas r ON r.producto_id=p.id AND r.estado='PUBLICADA'
        WHERE p.id IN (
        """
                + marks
                + """
        ) AND ps.sucursal_id=? AND p.activo AND ps.activo AND c.activo AND ps.precio_venta>0
        AND NOT EXISTS(SELECT 1 FROM recetas_escandallo re JOIN insumos i ON i.id=re.insumo_id WHERE re.receta_id=r.id AND i.control_stock='AUTOMATICO' AND NOT i.activo)
        ORDER BY p.id
        """
                + (lock ? " FOR SHARE OF p,ps,c" : ""),
            (rs, n) ->
                new Base(
                    rs.getLong(1),
                    rs.getString(2),
                    rs.getBigDecimal(3),
                    rs.getObject(4, Long.class)),
            args.toArray());
    var byId = new HashMap<Long, Base>();
    bases.forEach(p -> byId.put(p.id(), p));
    var options = optionRows(products, lock);
    var configurations = configurations(branchId, products);
    var quoted = new ArrayList<QuotedLine>();
    BigDecimal total = new BigDecimal("0.00");
    for (var line : lines) {
      long id = Values.id(line.productId());
      var base = byId.get(id);
      if (base == null)
        throw new BusinessException(
            BusinessException.Kind.CONFLICT,
            "Un producto ya no está listo para vender. Actualiza el pedido y revisa su receta y precio.");
      var configuration = configurations.get(id);
      if (line.pricingRevision() != null
              && Values.id(line.pricingRevision()) != configuration.pricing().revision()
          || line.optionRevision() != null
              && Values.id(line.optionRevision()) != configuration.choices().revision())
        throw new BusinessException(
            BusinessException.Kind.CONFLICT,
            "Cambió la configuración del producto. Actualiza el pedido antes de cobrar.");
      BigDecimal actualPrice = base.price();
      if (configuration.pricing().variable()) {
        if (line.pricingRevision() == null)
          throw BusinessException.invalid("Elige el precio de este producto antes de agregarlo.");
        actualPrice = Values.decimal(line.chosenPrice(), 12, 2, true, "Precio elegido");
        if (actualPrice.compareTo(configuration.pricing().minimum()) < 0
            || actualPrice.compareTo(configuration.pricing().maximum()) > 0)
          throw BusinessException.invalid(
              "El precio debe estar dentro del rango autorizado por el dueño.");
      } else if (line.chosenPrice() != null
          && Values.decimal(line.chosenPrice(), 12, 2, true, "Precio elegido")
                  .compareTo(base.price())
              != 0)
        throw new BusinessException(
            BusinessException.Kind.CONFLICT, "Cambió el precio fijo. Actualiza el pedido.");
      var selected =
          new HashSet<>(CounterRules.options(line.optionIds()).stream().map(Values::id).toList());
      var found =
          options.getOrDefault(id, List.of()).stream()
              .filter(op -> selected.contains(op.option().id()))
              .toList();
      if (found.size() != selected.size())
        throw new BusinessException(
            BusinessException.Kind.CONFLICT,
            "Una preferencia ya no está disponible para este producto. Revisa el pedido.");
      for (var group : configuration.choices().groups()) {
        if (!configuration.choices().enabled()) break;
        long count =
            found.stream().filter(o -> Objects.equals(o.option().groupId(), group.id())).count();
        if (count < group.minimum() || count > group.maximum())
          throw BusinessException.invalid(
              "Revisa «"
                  + group.name()
                  + "»: elige entre "
                  + group.minimum()
                  + " y "
                  + group.maximum()
                  + " respuestas.");
      }
      var groups = new HashSet<String>();
      var omitted = new HashSet<Long>();
      for (var option : found) {
        if (option.option().exclusiveGroup() != null
            && !groups.add(option.option().exclusiveGroup()))
          throw BusinessException.invalid(
              "Elige Pechuga o Pierna para cada preparación, no ambas.");
        if (option.omitted() != null && !omitted.add(option.omitted()))
          throw BusinessException.invalid("El mismo ingrediente no se puede retirar dos veces.");
        if (option.omitted() != null
            && base.recipe() != null
            && !Boolean.TRUE.equals(
                jdbc.queryForObject(
                    "SELECT EXISTS(SELECT 1 FROM recetas_escandallo WHERE receta_id=? AND insumo_id=? AND aplica_modalidad IN ('TODAS',?))",
                    Boolean.class,
                    base.recipe(),
                    option.omitted(),
                    modality)))
          throw new BusinessException(
              BusinessException.Kind.CONFLICT,
              "El ingrediente que quieres retirar no forma parte de esta preparación.");
      }
      BigDecimal subtotal =
          actualPrice
              .multiply(BigDecimal.valueOf(line.quantity()))
              .setScale(2, RoundingMode.UNNECESSARY);
      quoted.add(
          new QuotedLine(
              id,
              base.name(),
              line.quantity(),
              actualPrice,
              subtotal,
              base.recipe(),
              CounterRules.lineKey(line.productId(), line.lineId()),
              found.stream().map(OptionRow::option).toList(),
              configuration.pricing().revision(),
              configuration.choices().revision(),
              inventorySignature(
                  base.recipe(), found.stream().map(OptionRow::option).toList(), lock)));
      total = total.add(subtotal);
    }
    if (total.precision() > 12)
      throw BusinessException.invalid("El pedido supera el importe permitido.");
    for (int n = 0; n < lines.size(); n++)
      if (lines.get(n).inventoryRevision() != null
          && !Objects.equals(lines.get(n).inventoryRevision(), quoted.get(n).inventoryRevision()))
        throw new BusinessException(
            BusinessException.Kind.CONFLICT,
            "Cambió el control de inventario. Revisa el producto antes de cobrar.");
    validateStock(branchId, modality, quoted);
    return new Quote(List.copyOf(quoted), total);
  }

  private String inventorySignature(Long recipe, List<Option> options, boolean lock) {
    var ids = options.stream().map(Option::id).toList();
    String marks = ids.isEmpty() ? "NULL" : String.join(",", Collections.nCopies(ids.size(), "?"));
    var args = new ArrayList<Object>();
    args.add(recipe);
    args.addAll(ids);
    var rows =
        jdbc.query(
            "SELECT i.id,i.control_stock,i.activo FROM insumos i WHERE i.id IN (SELECT insumo_id FROM recetas_escandallo WHERE receta_id=? UNION SELECT insumo_id FROM modificador_insumos WHERE modificador_id IN ("
                + marks
                + ")) ORDER BY i.id"
                + (lock ? " FOR SHARE" : ""),
            (r, n) -> r.getLong(1) + ":" + r.getString(2) + ":" + r.getBoolean(3),
            args.toArray());
    try {
      return java.util.HexFormat.of()
          .formatHex(
              java.security.MessageDigest.getInstance("SHA-256")
                  .digest(
                      String.join(";", rows).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    } catch (java.security.NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  private void validateStock(long branch, String modality, List<QuotedLine> lines) {
    var needed = new TreeMap<Long, BigDecimal>();
    for (var line : lines) {
      var amounts = new HashMap<Long, BigDecimal>();
      jdbc.query(
          "SELECT re.insumo_id,sum(re.cantidad_bruta) cantidad FROM recetas_escandallo re JOIN insumos i ON i.id=re.insumo_id WHERE i.control_stock='AUTOMATICO' AND receta_id=? AND aplica_modalidad IN ('TODAS',?) GROUP BY insumo_id",
          (org.springframework.jdbc.core.RowCallbackHandler)
              r -> amounts.put(r.getLong(1), r.getBigDecimal(2)),
          line.recipeId(),
          modality);
      var original = Map.copyOf(amounts);
      for (var option : line.options()) {
        Long omitted =
            jdbc.queryForObject(
                "SELECT insumo_omitido_id FROM producto_modificadores WHERE producto_id=? AND modificador_id=?",
                Long.class,
                line.productId(),
                option.id());
        if (omitted != null)
          amounts.merge(
              omitted, original.getOrDefault(omitted, BigDecimal.ZERO).negate(), BigDecimal::add);
        jdbc.query(
            "SELECT mi.insumo_id,mi.cantidad_delta FROM modificador_insumos mi JOIN insumos i ON i.id=mi.insumo_id WHERE i.control_stock='AUTOMATICO' AND modificador_id=?",
            (org.springframework.jdbc.core.RowCallbackHandler)
                r -> amounts.merge(r.getLong(1), r.getBigDecimal(2), BigDecimal::add),
            option.id());
      }
      amounts.forEach(
          (id, amount) -> {
            if (amount.signum() < 0)
              throw BusinessException.invalid("Las opciones generan una cantidad inválida.");
            needed.merge(id, amount.multiply(BigDecimal.valueOf(line.quantity())), BigDecimal::add);
          });
    }
    needed.forEach(
        (id, quantity) -> {
          if (quantity.signum() > 0
              && jdbc.queryForObject(
                          "SELECT coalesce((SELECT stock_actual FROM inventario_sucursal WHERE sucursal_id=? AND insumo_id=?),0)",
                          BigDecimal.class,
                          branch,
                          id)
                      .compareTo(quantity)
                  < 0)
            throw new BusinessException(
                BusinessException.Kind.CONFLICT,
                "No alcanzan las existencias para las opciones y cantidades del pedido.");
        });
  }

  public byte[] photo(long branchId, UUID id) {
    branch(branchId);
    var bytes =
        jdbc.query(
            """
        SELECT m.contenido FROM catalogo_imagenes m WHERE m.id=? AND EXISTS(
         SELECT 1 FROM productos p JOIN productos_sucursal ps ON ps.producto_id=p.id
         JOIN categorias_producto c ON c.id=p.categoria_id
         WHERE p.imagen_url=? AND ps.sucursal_id=? AND p.activo AND ps.activo AND c.activo)
        """,
            (rs, n) -> rs.getBytes(1),
            id,
            "/api/v1/photos/" + id,
            branchId);
    if (bytes.isEmpty()) throw BusinessException.missing();
    return bytes.getFirst();
  }
}
