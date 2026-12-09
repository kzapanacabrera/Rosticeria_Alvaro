package com.spiedopos.platform.api;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/** Diario de reintentos: se usa dentro de la misma transacción que el efecto de negocio. */
@Component
public class OperationJournal {
  public record Result(UUID key, String kind, long id) {}

  private final JdbcTemplate jdbc;
  private final ObjectMapper json;

  public OperationJournal(JdbcTemplate jdbc, ObjectMapper json) {
    this.jdbc = jdbc;
    this.json = json;
  }

  public UUID key(String value) {
    try {
      var key = UUID.fromString(value);
      if (key.version() != 4 || !key.toString().equals(value)) throw new IllegalArgumentException();
      return key;
    } catch (Exception ex) {
      throw BusinessException.invalid("Actualiza el formulario para identificar la operación.");
    }
  }

  private String content(Object value) {
    try {
      return json.writeValueAsString(value);
    } catch (JsonProcessingException ex) {
      throw new IllegalStateException(ex);
    }
  }

  public Long begin(long branch, long user, String kind, UUID key, Object input) {
    jdbc.queryForObject(
        "SELECT pg_advisory_xact_lock(hashtextextended(?::text,108))",
        Object.class,
        key.toString());
    var old =
        jdbc.queryForList(
            "SELECT sucursal_id,usuario_id,clase,resultado_id,contenido=?::jsonb igual FROM operaciones_administrativas WHERE clave=?",
            content(input),
            key);
    if (old.isEmpty()) return null;
    var r = old.getFirst();
    if (((Number) r.get("sucursal_id")).longValue() != branch
        || ((Number) r.get("usuario_id")).longValue() != user
        || !kind.equals(r.get("clase"))
        || !Boolean.TRUE.equals(r.get("igual"))) throw BusinessException.conflict();
    return ((Number) r.get("resultado_id")).longValue();
  }

  public Result finish(long branch, long user, String kind, UUID key, Object input, long id) {
    jdbc.update(
        "INSERT INTO operaciones_administrativas(clave,sucursal_id,usuario_id,clase,contenido,resultado_id) VALUES(?,?,?,?,?::jsonb,?)",
        key,
        branch,
        user,
        kind,
        content(input),
        id);
    return new Result(key, kind, id);
  }

  public Result find(long branch, long user, String kind, String value) {
    var key = key(value);
    var rows =
        jdbc.query(
            "SELECT resultado_id FROM operaciones_administrativas WHERE clave=? AND sucursal_id=? AND usuario_id=? AND clase=?",
            (r, n) -> new Result(key, kind, r.getLong(1)),
            key,
            branch,
            user,
            kind);
    if (rows.isEmpty()) throw BusinessException.missing();
    return rows.getFirst();
  }

  public void actor(long user) {
    jdbc.queryForObject(
        "SELECT set_config('spiedo.usuario_id',?,true)", String.class, Long.toString(user));
  }
}
