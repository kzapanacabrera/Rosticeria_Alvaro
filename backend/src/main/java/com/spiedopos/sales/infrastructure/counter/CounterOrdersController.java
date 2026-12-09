package com.spiedopos.sales.infrastructure.counter;

import com.spiedopos.platform.api.*;
import jakarta.servlet.http.HttpServletResponse;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** Proyección operativa del día: no entrega importes, pagos, clientes ni claves de ticket. */
@RestController
@RequestMapping("/api/v1/counter/{branch}/orders")
@Transactional(
    readOnly = true,
    isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
public class CounterOrdersController {
  public record Specification(String name, String groupName) {}

  public record Line(long id, String name, BigDecimal quantity, List<Specification> options) {}

  public record Order(
      long id, String number, Instant issuedAt, String modality, String status, List<Line> lines) {}

  public record Page(List<Order> items, int page, int size, long total) {}

  private final JdbcTemplate j;
  private final CounterReadStore reads;

  public CounterOrdersController(JdbcTemplate j, CounterReadStore reads) {
    this.j = j;
    this.reads = reads;
  }

  @GetMapping
  public Page read(
      @PathVariable String branch,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "") String number,
      HttpServletResponse response) {
    response.setHeader("Cache-Control", "no-store");
    long local = Values.id(branch);
    reads.branch(local);
    if (page < 0 || page > 100000) throw BusinessException.invalid("Revisa la página.");
    String search = Values.optional(number, 40);
    if (search == null) search = "";
    if (!search.matches("[a-zA-Z0-9-]*"))
      throw BusinessException.invalid("Busca el número de pedido.");
    String suffix =
        search.matches("[0-9]+") ? "%-" + new java.math.BigInteger(search) : "%" + search + "%";
    var today = LocalDate.now(ZoneId.of("America/La_Paz"));
    Instant start = today.atStartOfDay(ZoneId.of("America/La_Paz")).toInstant(),
        end = today.plusDays(1).atStartOfDay(ZoneId.of("America/La_Paz")).toInstant();
    String where =
        " FROM ordenes o JOIN ventas_mostrador_operaciones v ON v.orden_id=o.id WHERE o.sucursal_id=? AND o.created_at>=? AND o.created_at<? AND o.numero_comanda ILIKE ?";
    var orders =
        j.query(
            "SELECT o.id,o.numero_comanda,o.created_at,o.modalidad,o.estado_cuenta"
                + where
                + " ORDER BY o.created_at DESC,o.id DESC LIMIT 24 OFFSET ?",
            (r, n) ->
                new Order(
                    r.getLong(1),
                    r.getString(2),
                    r.getTimestamp(3).toInstant(),
                    r.getString(4),
                    r.getString(5),
                    List.of()),
            local,
            java.sql.Timestamp.from(start),
            java.sql.Timestamp.from(end),
            suffix,
            (long) page * 24);
    var ids = orders.stream().map(Order::id).toList();
    var details = new HashMap<Long, List<Line>>();
    if (!ids.isEmpty()) {
      String marks = String.join(",", Collections.nCopies(ids.size(), "?"));
      var args = new ArrayList<Object>(ids);
      args.add(local);
      var rows =
          j.queryForList(
              "SELECT d.id,d.orden_id,d.producto_nombre_aplicado,d.cantidad,m.nombre_aplicado,m.nombre_grupo_aplicado FROM orden_detalles d LEFT JOIN orden_detalle_modificadores m ON m.orden_detalle_id=d.id WHERE d.orden_id IN ("
                  + marks
                  + ") AND d.sucursal_id=? ORDER BY d.id,m.id",
              args.toArray());
      var options = new LinkedHashMap<Long, List<Specification>>();
      var first = new LinkedHashMap<Long, Map<String, Object>>();
      for (var row : rows) {
        long id = ((Number) row.get("id")).longValue();
        first.putIfAbsent(id, row);
        if (row.get("nombre_aplicado") != null)
          options
              .computeIfAbsent(id, k -> new ArrayList<>())
              .add(
                  new Specification(
                      (String) row.get("nombre_aplicado"),
                      (String) row.get("nombre_grupo_aplicado")));
      }
      first.forEach(
          (id, row) ->
              details
                  .computeIfAbsent(
                      ((Number) row.get("orden_id")).longValue(), k -> new ArrayList<>())
                  .add(
                      new Line(
                          id,
                          (String) row.get("producto_nombre_aplicado"),
                          (BigDecimal) row.get("cantidad"),
                          List.copyOf(options.getOrDefault(id, List.of())))));
    }
    return new Page(
        orders.stream()
            .map(
                o ->
                    new Order(
                        o.id(),
                        o.number(),
                        o.issuedAt(),
                        o.modality(),
                        o.status(),
                        List.copyOf(details.getOrDefault(o.id(), List.of()))))
            .toList(),
        page,
        24,
        j.queryForObject(
            "SELECT count(*)" + where,
            Long.class,
            local,
            java.sql.Timestamp.from(start),
            java.sql.Timestamp.from(end),
            suffix));
  }
}
