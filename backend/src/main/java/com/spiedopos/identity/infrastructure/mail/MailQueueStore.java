package com.spiedopos.identity.infrastructure.mail;

import com.spiedopos.identity.domain.AccountSecurity.Delivery;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class MailQueueStore {
  private final JdbcTemplate jdbc;

  public MailQueueStore(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  @Transactional
  public Optional<Delivery> claim() {
    jdbc.update(
        "UPDATE identidad_correo_cola q SET estado='ERROR',contenido_cifrado=NULL,ultimo_error='VENCIDO',lease_id=NULL FROM identidad_codigos c JOIN usuarios u ON u.id=c.usuario_id WHERE c.id=q.id AND q.estado IN ('PENDIENTE','ENVIANDO') AND (c.consumido_at IS NOT NULL OR c.vence_at<=clock_timestamp() OR c.version_acceso<>u.version_acceso OR NOT u.activo OR q.intentos>=3 AND q.tomado_at<clock_timestamp()-interval '1 minute')");
    var rows =
        jdbc.queryForList(
            """
        SELECT q.id,q.contenido_cifrado,c.finalidad FROM identidad_correo_cola q JOIN identidad_codigos c ON c.id=q.id
        JOIN usuarios u ON u.id=c.usuario_id AND u.activo AND u.version_acceso=c.version_acceso
        WHERE q.intentos<3 AND q.disponible_at<=clock_timestamp() AND c.consumido_at IS NULL AND c.vence_at>clock_timestamp()
        AND (q.estado='PENDIENTE' OR q.estado='ENVIANDO' AND q.tomado_at<clock_timestamp()-interval '1 minute')
        ORDER BY q.disponible_at,q.id FOR UPDATE OF q SKIP LOCKED LIMIT 1
        """);
    if (rows.isEmpty()) return Optional.empty();
    var row = rows.getFirst();
    var id = (UUID) row.get("id");
    var lease = UUID.randomUUID();
    jdbc.update(
        "UPDATE identidad_correo_cola SET estado='ENVIANDO',intentos=intentos+1,tomado_at=clock_timestamp(),lease_id=? WHERE id=?",
        lease,
        id);
    return Optional.of(
        new Delivery(
            id, lease, (byte[]) row.get("contenido_cifrado"), (String) row.get("finalidad")));
  }

  @Transactional
  public void complete(Delivery task, boolean sent) {
    if (sent)
      jdbc.update(
          "UPDATE identidad_correo_cola SET estado='ENVIADO',contenido_cifrado=NULL,enviado_at=clock_timestamp(),ultimo_error=NULL,lease_id=NULL WHERE id=? AND lease_id=? AND estado='ENVIANDO'",
          task.id(),
          task.lease());
    else
      jdbc.update(
          "UPDATE identidad_correo_cola SET estado=CASE WHEN intentos>=3 THEN 'ERROR' ELSE 'PENDIENTE' END,contenido_cifrado=CASE WHEN intentos>=3 THEN NULL ELSE contenido_cifrado END,disponible_at=clock_timestamp()+interval '1 minute',ultimo_error='SMTP',lease_id=NULL WHERE id=? AND lease_id=? AND estado='ENVIANDO'",
          task.id(),
          task.lease());
  }

  @Transactional
  public void cleanup() {
    jdbc.update(
        "DELETE FROM identidad_codigos WHERE creado_at<clock_timestamp()-interval '7 days'");
    jdbc.update("DELETE FROM identidad_limites WHERE ultimo_at<clock_timestamp()-interval '1 day'");
  }
}
