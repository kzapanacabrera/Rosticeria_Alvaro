package com.spiedopos.sales.infrastructure.counter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.spiedopos.cash.api.CounterCash;
import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.inventory.api.CounterConsumption;
import com.spiedopos.payments.api.CounterPayments;
import com.spiedopos.platform.api.*;
import com.spiedopos.printing.api.CounterTickets;
import com.spiedopos.sales.application.counter.*;
import com.spiedopos.sales.domain.counter.CounterData.*;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.*;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CounterCheckoutAdapter implements CounterCheckoutStore {
  private final JdbcTemplate jdbc;
  private final ObjectMapper json;
  private final CounterReadStore reads;
  private final CounterCash cash;
  private final CurrentAccess access;
  private final CounterPayments payments;
  private final CounterConsumption inventory;
  private final CounterTickets tickets;

  public CounterCheckoutAdapter(
      JdbcTemplate jdbc,
      ObjectMapper json,
      CounterReadStore reads,
      CounterCash cash,
      CurrentAccess access,
      CounterPayments payments,
      CounterConsumption inventory,
      CounterTickets tickets) {
    this.jdbc = jdbc;
    this.json = json;
    this.reads = reads;
    this.cash = cash;
    this.access = access;
    this.payments = payments;
    this.inventory = inventory;
    this.tickets = tickets;
  }

  @Transactional
  public Receipt checkout(Checkout input) {
    try {
      return perform(input);
    } catch (DataAccessException ex) {
      var sql = findSql(ex);
      if (sql != null && Set.of("40001", "40P01").contains(sql.getSQLState()))
        throw new RetryTransaction();
      if (sql != null && Set.of("P0001", "P0002").contains(sql.getSQLState()))
        throw new BusinessException(
            BusinessException.Kind.CONFLICT,
            "No se registró la venta: revisa las existencias y que la caja siga abierta. Conservamos el pedido.");
      throw ex;
    }
  }

  private Receipt perform(Checkout input) {
    var key = CounterRules.key(input.operationId());
    long branchId = Values.id(input.branchId());
    jdbc.queryForObject(
        "SELECT pg_advisory_xact_lock(hashtextextended(?::text,103))",
        Object.class,
        key.toString());
    String request = write(input);
    var saved =
        jdbc.queryForList(
            "SELECT ticket::text,solicitud::text FROM ventas_mostrador_operaciones WHERE clave=?",
            key);
    if (!saved.isEmpty()) {
      if (!sameRequest(input, (String) saved.getFirst().get("solicitud")))
        throw new BusinessException(
            BusinessException.Kind.CONFLICT,
            "Esta operación ya se registró con otro contenido. Comprueba su ticket antes de cobrar.");
      return receipt((String) saved.getFirst().get("ticket"));
    }
    reads.branch(branchId);
    var turn = cash.lockOpen(branchId, Values.id(input.turnId()));
    long actor = turn.actorId();
    access.require(actor, branchId, "CREAR_ORDEN");
    access.require(actor, branchId, "COBRAR_ORDEN");
    access.require(actor, branchId, "OPERAR_INVENTARIO");
    jdbc.queryForObject(
        "SELECT set_config('spiedo.usuario_id',?,true)", String.class, Long.toString(actor));
    var quote =
        reads.quote(
            branchId,
            input.modality(),
            input.lines().stream()
                .map(
                    l ->
                        new LineInput(
                            l.productId(),
                            l.quantity(),
                            l.lineId(),
                            l.optionIds(),
                            l.unitPrice(),
                            l.pricingRevision(),
                            l.optionRevision(),
                            l.inventoryRevision()))
                .toList(),
            true);
    for (int n = 0; n < quote.lines().size(); n++) {
      var line = quote.lines().get(n);
      var expected = input.lines().get(n);
      if (line.unitPrice().compareTo(new BigDecimal(expected.unitPrice())) != 0
          || !Objects.equals(
              line.recipeId(), expected.recipeId() == null ? null : Values.id(expected.recipeId()))
          || expected.inventoryRevision() != null
              && !Objects.equals(line.inventoryRevision(), expected.inventoryRevision()))
        throw new BusinessException(
            BusinessException.Kind.CONFLICT,
            "Cambió el precio o la receta de un producto. Revisa el nuevo total antes de cobrar.");
    }
    var methods =
        jdbc.query(
            "SELECT id,nombre,tipo_agrupacion FROM formas_pago WHERE activo ORDER BY id FOR SHARE",
            (rs, n) -> new Method(rs.getLong(1), rs.getString(2), rs.getString(3)));
    var parts = PaymentSplit.resolve(input, quote.total(), methods);
    var channel =
        jdbc.queryForList(
            "SELECT id FROM canales_venta WHERE codigo=? AND activo AND NOT es_delivery",
            Long.class,
            input.modality());
    if (channel.isEmpty())
      throw BusinessException.invalid("Este tipo de atención no está disponible.");
    long orderId =
        jdbc.queryForObject(
            "INSERT INTO ordenes(sucursal_id,canal_venta_id,usuario_cajero_id,numero_comanda,modalidad) VALUES(?,?,?,'',?) RETURNING id",
            Long.class,
            branchId,
            channel.getFirst(),
            actor,
            input.modality());
    var detailIds = new ArrayList<Long>();
    for (var line : quote.lines()) {
      String notes =
          line.options().isEmpty()
              ? null
              : String.join(" · ", line.options().stream().map(Option::name).toList());
      long detail =
          jdbc.queryForObject(
              "INSERT INTO orden_detalles(orden_id,sucursal_id,producto_id,receta_id,producto_nombre_aplicado,cantidad,precio_unitario,notas_especiales) VALUES(?,?,?,?,?,?,?,?) RETURNING id",
              Long.class,
              orderId,
              branchId,
              line.productId(),
              line.recipeId(),
              line.name(),
              line.quantity(),
              line.unitPrice(),
              notes);
      detailIds.add(detail);
      for (var option : line.options())
        jdbc.update(
            "INSERT INTO orden_detalle_modificadores(orden_detalle_id,modificador_id,nombre_aplicado,precio_adicional_aplicado) VALUES(?,?,?,0)",
            detail,
            option.id(),
            option.name());
    }
    // Todos los saldos se reservan en orden estable; V3 calcula los consumos de inventario.
    jdbc.queryForList(
        """
        SELECT inv.insumo_id FROM inventario_sucursal inv WHERE inv.sucursal_id=? AND inv.insumo_id IN(
         SELECT re.insumo_id FROM recetas_escandallo re JOIN orden_detalles d ON d.receta_id=re.receta_id
         WHERE d.orden_id=? AND re.aplica_modalidad IN ('TODAS',?) UNION SELECT mi.insumo_id FROM orden_modificador_insumos mi JOIN orden_detalle_modificadores m ON m.id=mi.seleccion_id JOIN orden_detalles d ON d.id=m.orden_detalle_id WHERE d.orden_id=?) ORDER BY inv.insumo_id FOR UPDATE
        """,
        Long.class,
        branchId,
        orderId,
        input.modality(),
        orderId);
    for (long detail : detailIds) inventory.consume(detail, actor);
    for (var part : parts)
      payments.collect(
          orderId,
          branchId,
          turn.id(),
          actor,
          part.method().id(),
          part.applied(),
          part.received(),
          part.reference(),
          part.key());
    var breakdown =
        parts.stream()
            .map(
                p ->
                    new ReceiptPayment(
                        p.method().name(),
                        p.method().group(),
                        p.applied(),
                        p.received(),
                        p.received().subtract(p.applied())))
            .toList();
    BigDecimal change =
        breakdown.stream()
            .map(ReceiptPayment::change)
            .reduce(new BigDecimal("0.00"), BigDecimal::add);
    var cashParts = breakdown.stream().filter(p -> p.group().equals("EFECTIVO")).toList();
    BigDecimal received =
        (cashParts.isEmpty() ? breakdown : cashParts)
            .stream().map(ReceiptPayment::received).reduce(new BigDecimal("0.00"), BigDecimal::add);
    String paymentName =
        String.join(" + ", breakdown.stream().map(ReceiptPayment::method).toList());
    jdbc.update(
        "UPDATE ordenes SET estado_cuenta='CERRADA',estado_comanda='EN_PREPARACION' WHERE id=?",
        orderId);
    var receipt =
        jdbc.query(
                """
        SELECT o.numero_comanda,o.created_at,e.nombre_comercial,s.nombre,s.direccion
        FROM ordenes o JOIN sucursales s ON s.id=o.sucursal_id JOIN empresa e ON e.id=s.empresa_id WHERE o.id=?
        """,
                (rs, n) ->
                    new Receipt(
                        key,
                        orderId,
                        branchId,
                        rs.getString(3),
                        rs.getString(4),
                        rs.getString(5),
                        rs.getString(1),
                        rs.getTimestamp(2).toInstant(),
                        input.modality(),
                        quote.lines(),
                        quote.total(),
                        paymentName,
                        received,
                        change,
                        false,
                        breakdown,
                        tickets.style(branchId),
                        true),
                orderId)
            .getFirst();
    String frozen = write(receipt);
    long job = tickets.queue(orderId, branchId, actor, frozen);
    jdbc.update(
        "INSERT INTO ventas_mostrador_operaciones(clave,sucursal_id,orden_id,turno_caja_id,solicitud,ticket,trabajo_impresion_id) VALUES(?,?,?,?,?::jsonb,?::jsonb,?)",
        key,
        branchId,
        orderId,
        turn.id(),
        request,
        frozen,
        job);
    return receipt;
  }

  @Transactional(readOnly = true)
  public Receipt find(UUID key) {
    var found =
        jdbc.queryForList(
            "SELECT ticket::text FROM ventas_mostrador_operaciones WHERE clave=?",
            String.class,
            key);
    if (found.isEmpty()) throw BusinessException.missing();
    return receipt(found.getFirst());
  }

  @Transactional
  public Receipt requestPrint(UUID key, UUID requestId) {
    var rows =
        jdbc.queryForList(
            "SELECT v.trabajo_impresion_id,v.sucursal_id,o.usuario_cajero_id FROM ventas_mostrador_operaciones v JOIN ordenes o ON o.id=v.orden_id WHERE v.clave=?",
            key);
    if (rows.isEmpty()) throw BusinessException.missing();
    var row = rows.getFirst();
    return receipt(
        tickets.request(
            ((Number) row.get("trabajo_impresion_id")).longValue(),
            ((Number) row.get("sucursal_id")).longValue(),
            ((Number) row.get("usuario_cajero_id")).longValue(),
            requestId));
  }

  private boolean sameRequest(Checkout input, String previous) {
    try {
      return CounterRules.fingerprint(input)
          .equals(CounterRules.fingerprint(json.readValue(previous, Checkout.class)));
    } catch (Exception ex) {
      return false;
    }
  }

  private Receipt receipt(String text) {
    try {
      return json.readValue(text, Receipt.class);
    } catch (Exception ex) {
      throw new IllegalStateException("No se pudo recuperar el ticket guardado.");
    }
  }

  private String write(Object value) {
    try {
      return json.writeValueAsString(value);
    } catch (Exception ex) {
      throw new IllegalStateException("No se pudo preparar la operación.");
    }
  }

  private SQLException findSql(Throwable ex) {
    for (Throwable t = ex; t != null; t = t.getCause()) if (t instanceof SQLException s) return s;
    return null;
  }
}
