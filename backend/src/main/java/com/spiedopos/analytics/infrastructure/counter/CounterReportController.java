package com.spiedopos.analytics.infrastructure.counter;

import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.platform.api.*;
import jakarta.servlet.http.HttpSession;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/** Proyección financiera exclusiva de administración, nunca publicada al mostrador. */
@RestController
@RequestMapping("/api/v1/reports/counter/{branchId}")
@Transactional(
    readOnly = true,
    isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
public class CounterReportController {
  public record Product(long id, String name, BigDecimal quantity, BigDecimal total) {}

  public record Ticket(UUID key, String number, Instant issuedAt, BigDecimal total) {}

  public record Report(
      String date,
      long sales,
      BigDecimal total,
      List<Product> products,
      int page,
      int size,
      long productCount,
      List<Ticket> recent) {}

  private final JdbcTemplate jdbc;
  private final CurrentAccess access;

  public CounterReportController(JdbcTemplate jdbc, CurrentAccess access) {
    this.jdbc = jdbc;
    this.access = access;
  }

  @GetMapping
  public Report report(
      @PathVariable String branchId,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session,
      @RequestParam(defaultValue = "") String date,
      @RequestParam(defaultValue = "0") int page,
      @RequestParam(defaultValue = "") String from,
      @RequestParam(defaultValue = "") String to,
      @RequestParam(defaultValue = "false") boolean export) {
    var scope = access.selected(user, session);
    if (scope.branchId() != Values.id(branchId))
      throw new BusinessException(
          BusinessException.Kind.FORBIDDEN, "La sucursal cambió. Vuelve a abrir el informe.");
    access.require(user, scope.branchId(), "VER_MARGENES_UTILIDAD");
    if (page < 0 || page > 100000) throw BusinessException.invalid("Revisa la página solicitada.");
    var zone = ZoneId.of("America/La_Paz");
    LocalDate day;
    try {
      day = date.isBlank() ? LocalDate.now(zone) : LocalDate.parse(date);
    } catch (Exception ex) {
      throw BusinessException.invalid("Revisa la fecha del informe.");
    }
    var period =
        ReportPeriod.parse(
            from.isBlank() ? day.toString() : from,
            to.isBlank() ? (from.isBlank() ? day.toString() : from) : to);
    var start = period.start();
    var until = period.end();
    String base =
        " FROM ventas_mostrador_operaciones v JOIN ordenes o ON o.id=v.orden_id WHERE v.sucursal_id=? AND o.created_at>=? AND o.created_at<? AND o.estado_cuenta='CERRADA' ";
    var args =
        new Object[] {
          scope.branchId(), java.sql.Timestamp.from(start), java.sql.Timestamp.from(until)
        };
    long count = jdbc.queryForObject("SELECT count(*)" + base, Long.class, args);
    BigDecimal total =
        jdbc.queryForObject(
            "SELECT coalesce(sum((v.ticket->>'total')::numeric),0)" + base, BigDecimal.class, args);
    String products =
        " FROM ventas_mostrador_operaciones v JOIN ordenes o ON o.id=v.orden_id JOIN orden_detalles d ON d.orden_id=o.id WHERE v.sucursal_id=? AND o.created_at>=? AND o.created_at<? AND o.estado_cuenta='CERRADA' GROUP BY d.producto_id,d.producto_nombre_aplicado ";
    var items =
        jdbc.query(
            "SELECT d.producto_id,d.producto_nombre_aplicado,sum(d.cantidad),sum(d.total_linea)"
                + products
                + " ORDER BY sum(d.cantidad) DESC,d.producto_id,d.producto_nombre_aplicado LIMIT ? OFFSET ?",
            (rs, n) ->
                new Product(
                    rs.getLong(1), rs.getString(2), rs.getBigDecimal(3), rs.getBigDecimal(4)),
            scope.branchId(),
            java.sql.Timestamp.from(start),
            java.sql.Timestamp.from(until),
            export ? 10001 : 24,
            export ? 0L : (long) page * 24);
    if (export && items.size() > 10000)
      throw BusinessException.invalid("Reduce el período para descargar este reporte.");
    long productCount =
        jdbc.queryForObject(
            "SELECT count(*) FROM(SELECT d.producto_id" + products + ") p", Long.class, args);
    var recent =
        jdbc.query(
            "SELECT v.clave,o.numero_comanda,o.created_at,(v.ticket->>'total')::numeric"
                + base
                + " ORDER BY o.created_at DESC,o.id DESC LIMIT 10",
            (rs, n) ->
                new Ticket(
                    rs.getObject(1, UUID.class),
                    rs.getString(2),
                    rs.getTimestamp(3).toInstant(),
                    rs.getBigDecimal(4)),
            args);
    return new Report(
        period.from().equals(period.to())
            ? period.from().toString()
            : period.from() + " al " + period.to(),
        count,
        total,
        items,
        page,
        export ? 10000 : 24,
        productCount,
        recent);
  }

  public record SaleTicket(
      UUID key, String number, Instant issuedAt, BigDecimal total, String status) {}

  public record TicketPage(List<SaleTicket> items, int page, int size, long total) {}

  public record TicketDetail(com.fasterxml.jackson.databind.JsonNode ticket, String status) {}

  private CurrentAccess.Scope reportScope(String branch, Long user, HttpSession session) {
    var s = access.selected(user, session);
    if (s.branchId() != Values.id(branch))
      throw new BusinessException(BusinessException.Kind.FORBIDDEN, "Vuelve a elegir el local.");
    access.require(user, s.branchId(), "VER_MARGENES_UTILIDAD");
    return s;
  }

  @GetMapping("/tickets")
  public TicketPage tickets(
      @PathVariable String branchId,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session,
      @RequestParam String from,
      @RequestParam String to,
      @RequestParam(defaultValue = "") String number,
      @RequestParam(defaultValue = "0") int page) {
    var s = reportScope(branchId, user, session);
    var p = ReportPeriod.parse(from, to);
    if (page < 0 || page > 100000) throw BusinessException.invalid("Revisa la página solicitada.");
    String search = Values.optional(number, 40);
    search =
        search == null ? "" : search.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    boolean numeric = search.matches("[0-9]+");
    String needle = numeric ? search.replaceFirst("^0+(?!$)", "") : "%" + search + "%";
    String filter =
        numeric
            ? "regexp_replace(v.ticket->>'number','^SP-[0-9]{6}-','')=?"
            : "v.ticket->>'number' ILIKE ?";
    String base =
        " FROM ventas_mostrador_operaciones v JOIN ordenes o ON o.id=v.orden_id WHERE v.sucursal_id=? AND o.created_at>=? AND o.created_at<? AND "
            + filter;
    Object[] args = {
      s.branchId(), java.sql.Timestamp.from(p.start()), java.sql.Timestamp.from(p.end()), needle
    };
    long total = jdbc.queryForObject("SELECT count(*)" + base, Long.class, args);
    var rows =
        jdbc.query(
            "SELECT v.clave,v.ticket->>'number',o.created_at,(v.ticket->>'total')::numeric,o.estado_cuenta"
                + base
                + " ORDER BY o.created_at DESC,o.id DESC LIMIT 24 OFFSET ?",
            (r, n) ->
                new SaleTicket(
                    r.getObject(1, UUID.class),
                    r.getString(2),
                    r.getTimestamp(3).toInstant(),
                    r.getBigDecimal(4),
                    r.getString(5)),
            s.branchId(),
            java.sql.Timestamp.from(p.start()),
            java.sql.Timestamp.from(p.end()),
            needle,
            (long) page * 24);
    return new TicketPage(rows, page, 24, total);
  }

  @GetMapping("/tickets/{key}")
  public TicketDetail ticket(
      @PathVariable String branchId,
      @PathVariable UUID key,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session) {
    var s = reportScope(branchId, user, session);
    var rows =
        jdbc.queryForList(
            "SELECT v.ticket::text,o.estado_cuenta FROM ventas_mostrador_operaciones v JOIN ordenes o ON o.id=v.orden_id WHERE v.clave=? AND v.sucursal_id=?",
            key,
            s.branchId());
    if (rows.isEmpty()) throw BusinessException.missing();
    try {
      return new TicketDetail(
          new com.fasterxml.jackson.databind.ObjectMapper()
              .readTree((String) rows.getFirst().get("ticket")),
          (String) rows.getFirst().get("estado_cuenta"));
    } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
      throw new IllegalStateException(e);
    }
  }
}
