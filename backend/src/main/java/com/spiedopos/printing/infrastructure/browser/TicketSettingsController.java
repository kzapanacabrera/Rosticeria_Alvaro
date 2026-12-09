package com.spiedopos.printing.infrastructure.browser;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.platform.api.*;
import com.spiedopos.printing.api.TicketStyle;
import jakarta.servlet.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/business/{branch}/ticket")
public class TicketSettingsController {
  public record Config(TicketStyle style, long revision) {}

  private final CurrentAccess access;
  private final JdbcTemplate j;
  private final ObjectMapper json;
  private final com.spiedopos.printing.api.CounterTickets tickets;

  public TicketSettingsController(
      CurrentAccess access,
      JdbcTemplate j,
      ObjectMapper json,
      com.spiedopos.printing.api.CounterTickets tickets) {
    this.access = access;
    this.j = j;
    this.json = json;
    this.tickets = tickets;
  }

  private CurrentAccess.Scope scope(
      String branch, Long user, HttpSession session, HttpServletResponse response) {
    response.setHeader("Cache-Control", "no-store");
    var s = access.selected(user, session);
    if (s.branchId() != Values.id(branch))
      throw new BusinessException(BusinessException.Kind.FORBIDDEN, "Vuelve a elegir el local.");
    access.require(user, s.branchId(), "GESTIONAR_USUARIOS");
    access.requireSharedCatalog(user);
    return s;
  }

  @GetMapping
  public Config get(
      @PathVariable String branch,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session,
      HttpServletResponse response) {
    var s = scope(branch, user, session, response);
    var revisions =
        j.queryForList(
            "SELECT revision FROM configuracion_ticket WHERE sucursal_id=?",
            Long.class,
            s.branchId());
    return new Config(tickets.style(s.branchId()), revisions.isEmpty() ? 0 : revisions.getFirst());
  }

  @PutMapping
  @Transactional
  public Config save(
      @PathVariable String branch,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session,
      HttpServletResponse response,
      @RequestBody Config input) {
    var s = scope(branch, user, session, response);
    if (input == null || input.style() == null || input.revision() < 0)
      throw BusinessException.invalid("Completa el diseño del ticket.");
    var v = input.style();
    if (!java.util.Set.of("58", "80").contains(v.paper()))
      throw BusinessException.invalid("Elige papel de 58 u 80 mm.");
    var style =
        new TicketStyle(
            Values.text(v.title(), 80, "Título"),
            text(v.welcome(), 160),
            text(v.footer(), 400),
            text(v.extra(), 400),
            v.paper(),
            v.showLogo(),
            v.showAddress(),
            v.showPhone(),
            v.longDate(),
            null,
            "ALVARO_V1");
    String body;
    try {
      body = json.writeValueAsString(style);
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
    j.queryForObject(
        "SELECT set_config('spiedo.usuario_id',?,true)", String.class, Long.toString(user));
    int n =
        j.update(
            "INSERT INTO configuracion_ticket(sucursal_id,contenido,revision) SELECT ?,?::jsonb,1 WHERE ?=0 ON CONFLICT(sucursal_id) DO NOTHING",
            s.branchId(),
            body,
            input.revision());
    if (input.revision() != 0)
      n =
          j.update(
              "UPDATE configuracion_ticket SET contenido=?::jsonb,revision=revision+1,updated_at=clock_timestamp() WHERE sucursal_id=? AND revision=?",
              body,
              s.branchId(),
              input.revision());
    if (n != 1) throw BusinessException.conflict();
    return get(branch, user, session, response);
  }

  private String text(String s, int max) {
    String result = Values.optional(s, max);
    if (result != null && result.chars().anyMatch(c -> Character.isISOControl(c) && c != '\n'))
      throw BusinessException.invalid("Utiliza texto legible en el ticket.");
    return result == null ? "" : result;
  }
}
