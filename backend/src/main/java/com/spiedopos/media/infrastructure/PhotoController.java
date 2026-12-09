package com.spiedopos.media.infrastructure;

import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.platform.api.BusinessException;
import jakarta.servlet.http.HttpSession;
import java.util.UUID;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
public class PhotoController {
  private final JdbcTemplate jdbc;
  private final CurrentAccess access;

  public PhotoController(JdbcTemplate jdbc, CurrentAccess access) {
    this.jdbc = jdbc;
    this.access = access;
  }

  @GetMapping("/api/v1/photos/{id}")
  public ResponseEntity<byte[]> photo(
      @PathVariable UUID id,
      @AuthenticationPrincipal(expression = "id") Long userId,
      HttpSession session) {
    var scope = access.selected(userId, session);
    String ref = PhotoAdapter.PREFIX + id;
    boolean ingredients = scope.has("OPERAR_INVENTARIO") || scope.has("GESTIONAR_CATALOGO");
    boolean manage = access.canManageSharedCatalog(userId);
    var data =
        jdbc.query(
            """
      SELECT m.contenido FROM catalogo_imagenes m WHERE m.id=? AND (
       (? AND EXISTS(SELECT 1 FROM productos p JOIN productos_sucursal ps ON ps.producto_id=p.id
         WHERE p.imagen_url=? AND ps.sucursal_id=? AND (? OR (p.activo AND ps.activo))))
       OR (? AND EXISTS(SELECT 1 FROM insumos i WHERE i.imagen_url=?))
       OR (? AND EXISTS(SELECT 1 FROM productos p WHERE p.imagen_url=?)))
      """,
            (rs, n) -> rs.getBytes(1),
            id,
            scope.has("VER_CATALOGO"),
            ref,
            scope.branchId(),
            manage || scope.has("GESTIONAR_PRECIOS"),
            ingredients,
            ref,
            manage,
            ref);
    if (data.isEmpty()) throw BusinessException.missing();
    return ResponseEntity.ok()
        .contentType(MediaType.IMAGE_JPEG)
        .cacheControl(CacheControl.noStore())
        .header("X-Content-Type-Options", "nosniff")
        .body(data.getFirst());
  }
}
