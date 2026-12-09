package com.spiedopos.purchasing.infrastructure.receiving;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.platform.api.*;
import com.spiedopos.purchasing.application.*;
import com.spiedopos.purchasing.domain.PurchaseData.*;
import java.math.*;
import java.sql.SQLException;
import java.util.*;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class PurchaseAdapter implements PurchaseStore {
  private final JdbcTemplate jdbc;
  private final CurrentAccess access;
  private final ObjectMapper json;

  public PurchaseAdapter(JdbcTemplate jdbc, CurrentAccess access, ObjectMapper json) {
    this.jdbc = jdbc;
    this.access = access;
    this.json = json;
  }

  private void allowed(CurrentAccess.Scope s) {
    access.require(s.userId(), s.branchId(), "RECIBIR_COMPRA");
  }

  private record Ready(
      long ingredient,
      long presentation,
      String name,
      BigDecimal quantity,
      BigDecimal factor,
      BigDecimal price,
      BigDecimal declaredTotal) {}

  @Transactional
  public Receipt receive(CurrentAccess.Scope s, Input input) {
    try {
      return perform(s, input);
    } catch (DataAccessException ex) {
      for (Throwable t = ex; t != null; t = t.getCause())
        if (t instanceof SQLException sql) {
          if (Set.of("40001", "40P01").contains(sql.getSQLState())) throw new PurchaseStore.Retry();
          if ("23505".equals(sql.getSQLState()))
            throw new BusinessException(
                BusinessException.Kind.CONFLICT,
                "Ese comprobante ya está registrado en este local. Revisa el historial de compras.");
          if (Set.of("P0001", "P0002", "22003", "23514").contains(sql.getSQLState()))
            throw new BusinessException(
                BusinessException.Kind.CONFLICT,
                "No se registró la compra. Revisa cantidades, unidades e insumos; el inventario no cambió.");
        }
      throw ex;
    }
  }

  private Receipt perform(CurrentAccess.Scope s, Input input) {
    allowed(s);
    access.require(s.userId(), s.branchId(), "OPERAR_INVENTARIO");
    UUID key = PurchaseService.operation(input.operationId());
    jdbc.queryForObject(
        "SELECT pg_advisory_xact_lock(hashtextextended(?::text,106))",
        Object.class,
        key.toString());
    String request;
    try {
      var tree = json.<com.fasterxml.jackson.databind.node.ObjectNode>valueToTree(input);
      // Mantiene idéntica la petición histórica de clientes que envían precio unitario.
      for (var node : tree.withArray("lines"))
        if (node.path("lineTotal").isNull())
          ((com.fasterxml.jackson.databind.node.ObjectNode) node).remove("lineTotal");
      request = json.writeValueAsString(tree);
    } catch (Exception ex) {
      throw new IllegalStateException("No se pudo preparar la compra.");
    }
    var previous =
        jdbc.queryForList(
            "SELECT id,sucursal_id,usuario_id,solicitud_registro=?::jsonb igual FROM compras WHERE clave_operacion=?",
            request,
            key);
    if (!previous.isEmpty()) {
      var row = previous.getFirst();
      if (((Number) row.get("sucursal_id")).longValue() != s.branchId()
          || ((Number) row.get("usuario_id")).longValue() != s.userId()
          || !Boolean.TRUE.equals(row.get("igual"))) throw BusinessException.conflict();
      return get(s, ((Number) row.get("id")).longValue());
    }
    var ready = new ArrayList<Ready>();
    BigDecimal total = BigDecimal.ZERO.setScale(2);
    // Orden estable también para presentaciones de un mismo ingrediente.
    var sorted =
        input.lines().stream()
            .sorted(
                Comparator.comparing((LineInput l) -> Values.id(l.ingredientId()))
                    .thenComparing(l -> Values.id(l.presentationId())))
            .toList();
    String marks = String.join(",", Collections.nCopies(sorted.size(), "?"));
    var references =
        jdbc.queryForList(
            "SELECT ip.id,ip.insumo_id,ip.nombre,ip.factor_a_unidad_base,uc.permite_decimales compra_decimal,ub.permite_decimales base_decimal FROM insumo_presentaciones ip JOIN insumos i ON i.id=ip.insumo_id JOIN unidades_medida uc ON uc.id=ip.unidad_compra_id JOIN unidades_medida ub ON ub.id=i.unidad_medida_id WHERE ip.id IN ("
                + marks
                + ") AND i.activo ORDER BY i.id,ip.id FOR SHARE OF ip,i,uc,ub",
            sorted.stream().map(l -> Values.id(l.presentationId())).toArray());
    var byPresentation = new HashMap<Long, Map<String, Object>>();
    references.forEach(row -> byPresentation.put(((Number) row.get("id")).longValue(), row));
    for (var line : sorted) {
      var row = byPresentation.get(Values.id(line.presentationId()));
      if (row == null
          || ((Number) row.get("insumo_id")).longValue() != Values.id(line.ingredientId()))
        throw BusinessException.invalid(
            "Un insumo o su presentación ya no está disponible para comprar. Revisa el ingrediente y su presentación.");
      var factor = (BigDecimal) row.get("factor_a_unidad_base");
      if (factor.compareTo(new BigDecimal(line.factor())) != 0)
        throw new BusinessException(
            BusinessException.Kind.CONFLICT,
            "Cambió el contenido de una presentación. Actualiza la compra antes de registrarla.");
      BigDecimal qty = new BigDecimal(line.quantity()).setScale(6);
      BigDecimal declaredTotal =
          line.lineTotal() == null ? null : new BigDecimal(line.lineTotal()).setScale(2);
      BigDecimal price =
          declaredTotal == null
              ? new BigDecimal(line.unitPrice()).setScale(6)
              : declaredTotal.divide(qty, 6, RoundingMode.HALF_UP);
      if (price.precision() > 16)
        throw BusinessException.invalid(
            "El costo supera la precisión permitida. Revisa la cantidad y el precio total.");
      BigDecimal base = qty.multiply(factor).setScale(6, RoundingMode.HALF_UP);
      if (base.signum() <= 0
          || base.precision() > 16
          || !Boolean.TRUE.equals(row.get("compra_decimal")) && qty.stripTrailingZeros().scale() > 0
          || !Boolean.TRUE.equals(row.get("base_decimal")) && base.stripTrailingZeros().scale() > 0)
        throw BusinessException.invalid(
            "La cantidad no corresponde a las unidades de compra e inventario.");
      var subtotal =
          declaredTotal == null
              ? qty.multiply(price).setScale(2, RoundingMode.HALF_UP)
              : declaredTotal;
      var baseCost = subtotal.divide(base, 6, RoundingMode.HALF_UP);
      if (baseCost.precision() > 16 || subtotal.signum() > 0 && baseCost.signum() == 0)
        throw BusinessException.invalid(
            "El costo por unidad de inventario queda fuera de la precisión admitida. Revisa la cantidad y el precio total.");
      total = total.add(subtotal);
      if (subtotal.precision() > 12 || total.precision() > 12)
        throw BusinessException.invalid("La compra supera el importe permitido.");
      ready.add(
          new Ready(
              Values.id(line.ingredientId()),
              Values.id(line.presentationId()),
              (String) row.get("nombre"),
              qty,
              factor,
              price,
              declaredTotal));
    }
    jdbc.queryForObject(
        "SELECT set_config('spiedo.usuario_id',?,true)", String.class, Long.toString(s.userId()));
    String document = Values.optional(input.document(), 100);
    if (document == null) document = "INTERNO-" + key;
    long id =
        jdbc.queryForObject(
            "INSERT INTO compras(sucursal_id,usuario_id,documento_proveedor,fecha_documento,observaciones,clave_operacion,solicitud_registro) VALUES(?,?,?,?,?,?,?::jsonb) RETURNING id",
            Long.class,
            s.branchId(),
            s.userId(),
            document,
            input.date(),
            Values.optional(input.notes(), 1000),
            key,
            request);
    for (var line : ready)
      jdbc.update(
          "INSERT INTO compra_detalles(compra_id,sucursal_id,insumo_id,presentacion_id,presentacion_nombre,cantidad_compra,factor_a_unidad_base,precio_unitario_compra,importe_total_declarado) VALUES(?,?,?,?,?,?,?,?,?)",
          id,
          s.branchId(),
          line.ingredient(),
          line.presentation(),
          line.name(),
          line.quantity(),
          line.factor(),
          line.price(),
          line.declaredTotal());
    // V3 genera movimientos y promedio. Nunca escribir stock/costo aquí.
    jdbc.update("UPDATE compras SET estado='RECIBIDA' WHERE id=?", id);
    return get(s, id);
  }

  public Receipt operation(CurrentAccess.Scope s, String key) {
    allowed(s);
    var ids =
        jdbc.queryForList(
            "SELECT id FROM compras WHERE clave_operacion=? AND sucursal_id=?",
            Long.class,
            PurchaseService.operation(key),
            s.branchId());
    if (ids.isEmpty()) throw BusinessException.missing();
    return get(s, ids.getFirst());
  }

  public Receipt get(CurrentAccess.Scope s, long id) {
    allowed(s);
    var rows =
        jdbc.query(
            "SELECT * FROM compras WHERE id=? AND sucursal_id=? AND estado='RECIBIDA'",
            (r, n) ->
                new Receipt(
                    r.getLong("id"),
                    r.getLong("sucursal_id"),
                    r.getString("documento_proveedor"),
                    r.getObject("fecha_documento", java.time.LocalDate.class),
                    r.getTimestamp("fecha_recepcion").toInstant(),
                    r.getString("observaciones"),
                    BigDecimal.ZERO,
                    List.of()),
            id,
            s.branchId());
    if (rows.isEmpty()) throw BusinessException.missing();
    var lines =
        jdbc.query(
            "SELECT d.*,i.nombre,u.simbolo FROM compra_detalles d JOIN insumos i ON i.id=d.insumo_id JOIN unidades_medida u ON u.id=i.unidad_medida_id WHERE d.compra_id=? ORDER BY d.id",
            (r, n) ->
                new Line(
                    r.getLong("id"),
                    r.getLong("insumo_id"),
                    r.getString("nombre"),
                    r.getString("simbolo"),
                    r.getString("presentacion_nombre"),
                    r.getBigDecimal("cantidad_compra"),
                    r.getBigDecimal("factor_a_unidad_base"),
                    r.getBigDecimal("cantidad_base"),
                    r.getBigDecimal("precio_unitario_compra"),
                    r.getBigDecimal("total_linea"),
                    r.getBoolean("afecta_inventario")),
            id);
    var h = rows.getFirst();
    return new Receipt(
        h.id(),
        h.branchId(),
        h.document(),
        h.date(),
        h.receivedAt(),
        h.notes(),
        lines.stream().map(Line::total).reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add),
        lines);
  }

  public Page list(CurrentAccess.Scope s, int page) {
    allowed(s);
    if (page < 0 || page > 100000) throw BusinessException.invalid("Revisa la página.");
    var items =
        jdbc.query(
            "SELECT c.id,c.documento_proveedor,c.fecha_documento,c.fecha_recepcion,(SELECT sum(d.total_linea) FROM compra_detalles d WHERE d.compra_id=c.id) total FROM compras c WHERE c.sucursal_id=? AND c.estado='RECIBIDA' ORDER BY c.fecha_recepcion DESC,c.id DESC LIMIT 24 OFFSET ?",
            (r, n) ->
                new Summary(
                    r.getLong(1),
                    r.getString(2),
                    r.getObject(3, java.time.LocalDate.class),
                    r.getTimestamp(4).toInstant(),
                    r.getBigDecimal(5)),
            s.branchId(),
            (long) page * 24);
    return new Page(
        items,
        page,
        24,
        jdbc.queryForObject(
            "SELECT count(*) FROM compras WHERE sucursal_id=? AND estado='RECIBIDA'",
            Long.class,
            s.branchId()));
  }
}
