package com.spiedopos.identity.infrastructure.web;

import com.spiedopos.identity.infrastructure.security.AccountPrincipal;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import java.util.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

@RestController
public class IdentityController {
  private final IdentitySessions sessions;
  private final com.spiedopos.identity.application.UserManagementService users;

  public IdentityController(
      IdentitySessions sessions, com.spiedopos.identity.application.UserManagementService users) {
    this.sessions = sessions;
    this.users = users;
  }

  public record BranchRequest(
      @jakarta.validation.constraints.NotNull @Pattern(regexp = "[1-9][0-9]{0,18}")
          String branchId) {}

  public record Task(String key, String title, String description, boolean available) {}

  public record Workspace(String title, String message, List<Task> tasks) {}

  @GetMapping("/api/v1/auth/csrf")
  public Map<String, String> csrf(CsrfToken token) {
    return Map.of("token", token.getToken(), "headerName", token.getHeaderName());
  }

  @GetMapping("/api/v1/auth/me")
  public IdentitySessions.SessionView me(
      @AuthenticationPrincipal AccountPrincipal user, HttpSession session) {
    return sessions.view(user.id(), session);
  }

  @PostMapping("/api/v1/auth/branch")
  public IdentitySessions.SessionView branch(
      @AuthenticationPrincipal AccountPrincipal user,
      HttpSession session,
      @Valid @RequestBody BranchRequest request) {
    return sessions.select(user.id(), Long.parseLong(request.branchId()), session);
  }

  @GetMapping("/api/v1/workspace")
  public Workspace workspace(@AuthenticationPrincipal AccountPrincipal user, HttpSession session) {
    var branch = sessions.requireSelected(user.id(), session);
    var permissions = branch.permissions();
    var tasks = new ArrayList<Task>();
    if (permissions.contains("REGISTRAR_MERMA"))
      tasks.add(
          new Task("waste", "Registrar pérdida", "Anotar lo que no se pudo aprovechar.", true));
    if (permissions.contains("AUTORIZAR_DEVOLUCION"))
      tasks.add(
          new Task(
              "refunds",
              "Ventas y devoluciones",
              "Revisar cobros, devolver dinero o anular una venta.",
              true));
    if (permissions.contains("RECIBIR_COMPRA"))
      tasks.add(
          new Task(
              "purchasing",
              "Compras de insumos",
              "Registrar lo que llega y sumar sus cantidades al inventario.",
              true));
    if (permissions.contains("AJUSTAR_INVENTARIO"))
      tasks.add(
          new Task(
              "inventory", "Inventario", "Revisar los insumos y lo que hace falta reponer.", true));
    String title =
        permissions.contains("VER_MARGENES_UTILIDAD") ? "Tu negocio, a mano" : "Listo para atender";
    if (permissions.contains("VER_MARGENES_UTILIDAD"))
      tasks.add(
          new Task(
              "reports",
              "Lo vendido",
              "Consultar productos vendidos y recuperar tickets del mostrador.",
              true));
    if (permissions.contains("VER_MARGENES_UTILIDAD")
        && permissions.contains("VER_COSTOS_REALES")) {
      tasks.add(
          new Task(
              "expenses",
              "Gastos del negocio",
              "Registrar alquiler, servicios, sueldos y otros gastos.",
              true));
      tasks.add(
          new Task(
              "payments",
              "Pagos y movimientos de caja",
              "Registrar pagos de compras, gastos pendientes, retiros y entradas de dinero.",
              true));
    }
    if (permissions.contains("VER_CATALOGO"))
      tasks.add(
          new Task(
              "catalog",
              "Productos y precios",
              "Crear productos, subir fotos y preparar precios y recetas.",
              true));
    if (permissions.contains("GESTIONAR_PRECIOS"))
      tasks.add(
          new Task(
              "menu",
              "Menú para clientes",
              "Ver, descargar e imprimir la carta con los precios actuales.",
              true));
    if (users.canManage(user.id(), branch.id())) {
      tasks.add(
          new Task(
              "business",
              "Datos del negocio y ticket",
              "Completar el nombre, dirección y teléfono que identifican tu negocio.",
              true));
      tasks.add(
          0,
          new Task(
              "users",
              "Usuarios y accesos",
              "Crear usuarios, asignar trabajos y administrar contraseñas.",
              true));
    }
    return new Workspace(
        title,
        "El mostrador está listo para pedidos. Aquí puedes administrar productos, fotos, existencias y accesos.",
        tasks);
  }
}
