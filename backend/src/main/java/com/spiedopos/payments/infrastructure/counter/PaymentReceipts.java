package com.spiedopos.payments.infrastructure.counter;

import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.platform.api.*;
import java.io.*;
import java.util.*;
import javax.imageio.ImageIO;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class PaymentReceipts {
  public record Receipt(UUID id, String name, String type, byte[] bytes) {}

  public record Uploaded(UUID id, String name, String type) {}

  private final JdbcTemplate j;
  private final CurrentAccess access;

  public PaymentReceipts(JdbcTemplate j, CurrentAccess access) {
    this.j = j;
    this.access = access;
  }

  private void allowed(CurrentAccess.Scope s) {
    access.require(s.userId(), s.branchId(), "VER_COSTOS_REALES");
    access.require(s.userId(), s.branchId(), "VER_MARGENES_UTILIDAD");
  }

  @Transactional
  public Uploaded upload(CurrentAccess.Scope s, String name, byte[] bytes) throws IOException {
    allowed(s);
    access.require(s.userId(), s.branchId(), "AUTORIZAR_RETIRO");
    if (bytes.length == 0 || bytes.length > 5242880)
      throw BusinessException.invalid("El comprobante debe ocupar hasta 5 MB.");
    String type;
    if (new String(bytes, 0, Math.min(5, bytes.length), java.nio.charset.StandardCharsets.US_ASCII)
        .equals("%PDF-")) {
      String end =
          new String(
              bytes,
              Math.max(0, bytes.length - 2048),
              Math.min(bytes.length, 2048),
              java.nio.charset.StandardCharsets.US_ASCII);
      if (!end.contains("%%EOF")) throw BusinessException.invalid("El PDF está incompleto.");
      type = "application/pdf";
    } else {
      try (var stream = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
        var readers = ImageIO.getImageReaders(stream);
        if (!readers.hasNext())
          throw BusinessException.invalid("Selecciona un PDF o una imagen JPG/PNG.");
        var reader = readers.next();
        try {
          reader.setInput(stream);
          String format = reader.getFormatName().toLowerCase(Locale.ROOT);
          if (!Set.of("jpeg", "jpg", "png").contains(format)
              || (long) reader.getWidth(0) * reader.getHeight(0) > 20000000)
            throw BusinessException.invalid(
                "Selecciona una imagen JPG/PNG de hasta 20 megapíxeles.");
          var picture = reader.read(0);
          var out = new ByteArrayOutputStream();
          ImageIO.write(picture, format.equals("png") ? "png" : "jpg", out);
          bytes = out.toByteArray();
          type = format.equals("png") ? "image/png" : "image/jpeg";
        } finally {
          reader.dispose();
        }
      }
    }
    if (bytes.length > 5242880) throw BusinessException.invalid("La imagen procesada supera 5 MB.");
    String safe = Objects.toString(name, "Comprobante").replaceAll("[\\\\/\\p{Cntrl}]", "_");
    if (safe.length() > 100) safe = safe.substring(0, 100);
    safe =
        safe.replaceAll("\\.[^.]+$", "")
            + (type.equals("application/pdf")
                ? ".pdf"
                : type.equals("image/png") ? ".png" : ".jpg");
    UUID id = UUID.randomUUID();
    j.update(
        "INSERT INTO comprobantes_pago(id,sucursal_id,usuario_id,nombre,tipo,contenido) VALUES(?,?,?,?,?,?)",
        id,
        s.branchId(),
        s.userId(),
        safe,
        type,
        bytes);
    return new Uploaded(id, safe, type);
  }

  public Receipt get(CurrentAccess.Scope s, UUID id) {
    allowed(s);
    var rows =
        j.query(
            "SELECT id,nombre,tipo,contenido FROM comprobantes_pago c WHERE id=? AND sucursal_id=? AND (usuario_id=? OR EXISTS(SELECT 1 FROM comprobantes_operacion o WHERE o.comprobante_id=c.id))",
            (r, n) ->
                new Receipt(
                    r.getObject(1, UUID.class), r.getString(2), r.getString(3), r.getBytes(4)),
            id,
            s.branchId(),
            s.userId());
    if (rows.isEmpty()) throw BusinessException.missing();
    return rows.getFirst();
  }

  public void bind(CurrentAccess.Scope s, String id, UUID key) {
    if (id == null) return;
    UUID uuid;
    try {
      uuid = UUID.fromString(id);
    } catch (Exception e) {
      throw BusinessException.invalid("Revisa el comprobante adjunto.");
    }
    if (j.queryForList(
            "SELECT id FROM comprobantes_pago WHERE id=? AND sucursal_id=? AND usuario_id=? FOR UPDATE",
            uuid,
            s.branchId(),
            s.userId())
        .isEmpty()) throw BusinessException.missing();
    if (Boolean.TRUE.equals(
        j.queryForObject(
            "SELECT EXISTS(SELECT 1 FROM comprobantes_operacion WHERE comprobante_id=?)",
            Boolean.class,
            uuid)))
      throw BusinessException.invalid(
          "Este comprobante ya está asociado a otro movimiento. Selecciona el documento de este pago.");
    j.update("INSERT INTO comprobantes_operacion(clave,comprobante_id) VALUES(?,?)", key, uuid);
  }
}
