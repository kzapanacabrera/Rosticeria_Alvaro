package com.spiedopos.printing.infrastructure.browser;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.spiedopos.platform.api.BusinessException;
import com.spiedopos.printing.api.CounterTickets;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Cola persistente para impresión dirigida por la persona desde el navegador. */
@Service
public class BrowserTicketAdapter implements CounterTickets {
  private final JdbcTemplate jdbc;
  private final ObjectMapper json;

  public BrowserTicketAdapter(JdbcTemplate jdbc, ObjectMapper json) {
    this.jdbc = jdbc;
    this.json = json;
  }

  public com.spiedopos.printing.api.TicketStyle style(long branchId) {
    var values =
        jdbc.queryForList(
            "SELECT contenido::text FROM configuracion_ticket WHERE sucursal_id=?",
            String.class,
            branchId);
    try {
      var value =
          values.isEmpty()
              ? com.spiedopos.printing.api.TicketStyle.defaults()
              : json.readValue(values.getFirst(), com.spiedopos.printing.api.TicketStyle.class);
      String phone =
          jdbc.queryForObject("SELECT telefono FROM sucursales WHERE id=?", String.class, branchId);
      return new com.spiedopos.printing.api.TicketStyle(
          value.title(),
          value.welcome(),
          value.footer(),
          value.extra(),
          value.paper(),
          value.showLogo(),
          value.showAddress(),
          value.showPhone(),
          value.longDate(),
          phone,
          value.logo());
    } catch (Exception e) {
      throw new IllegalStateException("No se pudo recuperar el diseño del ticket.", e);
    }
  }

  @Transactional
  public long queue(long orderId, long branchId, long actorId, String receiptJson) {
    return jdbc.queryForObject(
        "INSERT INTO trabajos_impresion(sucursal_id,orden_id,clave_idempotencia,contenido,usuario_solicito_id,destino) VALUES(?,?,?,?::jsonb,?,'NAVEGADOR') RETURNING id",
        Long.class,
        branchId,
        orderId,
        UUID.randomUUID(),
        receiptJson,
        actorId);
  }

  @Transactional
  public String request(long originalJobId, long branchId, long actorId, UUID requestId) {
    var original =
        jdbc.queryForList(
            "SELECT id,orden_id,intentos,contenido::text FROM trabajos_impresion WHERE id=? AND sucursal_id=? AND destino='NAVEGADOR' FOR UPDATE",
            originalJobId,
            branchId);
    if (original.isEmpty()) throw BusinessException.missing();
    long orderId = ((Number) original.getFirst().get("orden_id")).longValue();
    var existing =
        jdbc.queryForList(
            "SELECT contenido::text FROM trabajos_impresion WHERE clave_idempotencia=? AND orden_id=? AND sucursal_id=? AND destino='NAVEGADOR'",
            String.class,
            requestId,
            orderId,
            branchId);
    if (!existing.isEmpty()) return existing.getFirst();
    jdbc.queryForObject(
        "SELECT set_config('spiedo.usuario_id',?,true)", String.class, Long.toString(actorId));
    boolean copy = ((Number) original.getFirst().get("intentos")).intValue() > 0;
    String content;
    try {
      var node = (ObjectNode) json.readTree((String) original.getFirst().get("contenido"));
      node.put("copy", copy);
      content = json.writeValueAsString(node);
    } catch (Exception ex) {
      throw new IllegalStateException("No se pudo recuperar el ticket guardado.");
    }
    if (copy) {
      jdbc.update(
          "INSERT INTO trabajos_impresion(sucursal_id,orden_id,clave_idempotencia,contenido,usuario_solicito_id,destino,es_reimpresion,intentos) VALUES(?,?,?,?::jsonb,?,'NAVEGADOR',true,1)",
          branchId,
          orderId,
          requestId,
          content,
          actorId);
      jdbc.update("UPDATE trabajos_impresion SET intentos=intentos+1 WHERE id=?", originalJobId);
    } else
      jdbc.update(
          "UPDATE trabajos_impresion SET clave_idempotencia=?,intentos=1 WHERE id=?",
          requestId,
          originalJobId);
    // El diálogo no confirma salida de papel: no marcar ENVIADO.
    return content;
  }
}
