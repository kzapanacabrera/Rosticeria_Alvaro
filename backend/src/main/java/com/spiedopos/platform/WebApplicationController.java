package com.spiedopos.platform;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/** Las rutas de pantalla vuelven al punto de entrada de React; /api conserva su contrato. */
@Controller
public class WebApplicationController {
  @GetMapping({
    "/",
    "/entrar",
    "/recuperar-contrasena",
    "/mi-cuenta",
    "/sucursal",
    "/inicio",
    "/cerrar-caja",
    "/vendido",
    "/resumen",
    "/gastos",
    "/gastos/{id}/corregir",
    "/ventas",
    "/ventas/{id}",
    "/perdidas",
    "/pagos",
    "/pagos/correcciones",
    "/inventario/costos",
    "/compras/{id}/corregir",
    "/ticket/{id}",
    "/existencias",
    "/existencias/{id}/inicio",
    "/inventario",
    "/inventario/movimiento",
    "/inventario/{id}/inicio",
    "/inventario/{id}/presentaciones",
    "/inventario/{id}/movimientos",
    "/compras",
    "/compras/nueva",
    "/compras/{id}",
    "/usuarios",
    "/usuarios/nuevo",
    "/usuarios/{id}/editar",
    "/usuarios/{id}/contrasena",
    "/productos",
    "/productos/categorias",
    "/ingredientes/categorias",
    "/productos/nuevo",
    "/productos/{id}",
    "/productos/{id}/editar",
    "/productos/{id}/precio",
    "/productos/{id}/foto",
    "/productos/{id}/receta",
    "/productos/{id}/inventario",
    "/productos/{id}/opciones",
    "/ingredientes",
    "/ingredientes/nuevo",
    "/ingredientes/{id}",
    "/ingredientes/{id}/foto",
    "/menu",
    "/negocio"
  })
  public String page() {
    return "forward:/index.html";
  }
}
