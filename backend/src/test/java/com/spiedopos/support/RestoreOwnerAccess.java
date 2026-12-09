package com.spiedopos.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.spiedopos.SpiedoPosApplication;
import com.spiedopos.identity.application.UserManagementService;
import com.spiedopos.identity.domain.UserManagement.*;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.*;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

/** Recuperación local autorizada: requiere credenciales de BD y respaldo. No va en el JAR. */
public final class RestoreOwnerAccess {
  public static void main(String[] args) throws Exception {
    var settings = LocalConnection.read();
    var backup =
        Path.of(System.getProperty("spiedo.owner.backup", "")).toAbsolutePath().normalize();
    var root = Path.of("local-data").toAbsolutePath().normalize();
    if (!backup.startsWith(root.resolve("backups"))
        || !Files.isRegularFile(backup)
        || Files.size(backup) == 0)
      throw new IllegalArgumentException("Se requiere el respaldo previo de la base persistente.");
    String expected = System.getProperty("spiedo.owner.database", "");
    if (!expected.equals("rosdticeria_Alvaro"))
      throw new IllegalArgumentException("Identifica expresamente la base persistente autorizada.");
    try (var connection = settings.open();
        var statement = connection.createStatement();
        var result =
            statement.executeQuery(
                "SELECT current_database(),max(version::int) FROM flyway_schema_history WHERE success AND version ~ '^[0-9]+$' GROUP BY 1")) {
      if (!result.next() || !expected.equals(result.getString(1)) || result.getInt(2) != 114)
        throw new IllegalArgumentException(
            "Comprueba la base y completa antes las migraciones pendientes.");
    }
    var credentialPath = root.resolve("acceso-dueno.json");
    if (Files.exists(credentialPath))
      throw new IllegalStateException(
          "Ya existe el archivo privado de acceso del dueño. No se repite ni se reemplaza ninguna cuenta.");
    var app = new SpringApplication(SpiedoPosApplication.class, LocalDemo.DemoServerConfig.class);
    try (var context =
        app.run(
            "--spring.datasource.url=" + settings.url(),
            "--spring.datasource.username=" + settings.username(),
            "--spring.datasource.password=" + settings.password(),
            "--server.address=127.0.0.1",
            "--server.port=0",
            "--server.servlet.session.cookie.secure=false",
            "--spiedo.demo=false",
            "--spiedo.recovery.mail-enabled=false",
            "--spiedo.recovery.worker-enabled=false")) {
      var j = context.getBean(JdbcTemplate.class);
      var users = context.getBean(UserManagementService.class);
      var mapper = context.getBean(ObjectMapper.class);
      if (Boolean.TRUE.equals(
          j.queryForObject(
              "SELECT EXISTS(SELECT 1 FROM usuarios WHERE lower(usuario)='dueno')", Boolean.class)))
        throw new IllegalStateException(
            "El usuario dueno ya existe; no se sobrescribio su contraseña.");
      long actor = 0, branch = 0;
      var branches =
          j.queryForList(
              "SELECT s.id FROM sucursales s JOIN empresa e ON e.id=s.empresa_id WHERE s.activa AND e.activo ORDER BY s.id",
              Long.class);
      if (branches.isEmpty())
        throw new IllegalStateException("Falta el local activo; no se crea otro ficticio.");
      for (long candidate :
          j.queryForList("SELECT id FROM usuarios WHERE activo ORDER BY id", Long.class)) {
        if (users.canManage(candidate, branches.getFirst())) {
          actor = candidate;
          branch = branches.getFirst();
          break;
        }
      }
      if (actor == 0)
        throw new IllegalStateException(
            "No se encontro un administrador global activo. Se requiere revisar su recuperacion, sin saltar la proteccion.");
      long role = j.queryForObject("SELECT id FROM roles WHERE codigo='ADMIN'", Long.class);
      var assignments =
          branches.stream()
              .map(id -> new AssignmentInput(Long.toString(id), Long.toString(role)))
              .toList();
      var random = new SecureRandom();
      var alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789";
      var password = new StringBuilder("Betty-");
      for (int i = 0; i < 12; i++)
        password.append(alphabet.charAt(random.nextInt(alphabet.length())));
      var credentials = new LinkedHashMap<String, Object>();
      credentials.put("database", expected);
      credentials.put("username", "dueno");
      credentials.put("password", password.toString());
      credentials.put("status", "PREPARADO");
      credentials.put("loginUrl", "http://127.0.0.1:5173/entrar");
      Files.writeString(
          credentialPath,
          mapper.writerWithDefaultPrettyPrinter().writeValueAsString(credentials),
          StandardCharsets.UTF_8,
          StandardOpenOption.CREATE_NEW);
      var owner =
          users.create(
              actor,
              branch,
              new CreateInput(
                  new ProfileInput("Dueño administrador", "dueno", true, null, assignments),
                  password.toString()));
      credentials.put("userId", Long.toString(owner.id()));
      credentials.put("status", "CREADO");
      Files.writeString(
          credentialPath,
          mapper.writerWithDefaultPrettyPrinter().writeValueAsString(credentials),
          StandardCharsets.UTF_8);
      int port = ((ServletWebServerApplicationContext) context).getWebServer().getPort();
      verifyLogin(mapper, port, password.toString(), branch);
      credentials.put("status", "VERIFICADO");
      Files.writeString(
          credentialPath,
          mapper.writerWithDefaultPrettyPrinter().writeValueAsString(credentials),
          StandardCharsets.UTF_8);
      System.out.println(
          "Acceso del dueño creado y verificado por HTTP. Credencial exclusivamente en local-data/acceso-dueno.json. No se cambiaron contraseñas anteriores ni se enviaron correos.");
    }
  }

  private static void verifyLogin(ObjectMapper json, int port, String password, long branch)
      throws Exception {
    var cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
    var client =
        HttpClient.newBuilder()
            .cookieHandler(cookies)
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    String base = "http://127.0.0.1:" + port;
    JsonNode csrf = json.readTree(get(client, base + "/api/v1/auth/csrf").body());
    var login =
        client.send(
            HttpRequest.newBuilder(URI.create(base + "/api/v1/auth/login"))
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .header(csrf.get("headerName").asText(), csrf.get("token").asText())
                .POST(
                    HttpRequest.BodyPublishers.ofString(
                        "username=dueno&password="
                            + URLEncoder.encode(password, StandardCharsets.UTF_8)))
                .build(),
            HttpResponse.BodyHandlers.ofString());
    if (login.statusCode() != 200)
      throw new IllegalStateException(
          "La cuenta se creo, pero no se confirmo su inicio de sesion. Consulta el archivo privado antes de repetir.");
    csrf = json.readTree(get(client, base + "/api/v1/auth/csrf").body());
    var selected =
        client.send(
            HttpRequest.newBuilder(URI.create(base + "/api/v1/auth/branch"))
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/json")
                .header(csrf.get("headerName").asText(), csrf.get("token").asText())
                .POST(
                    HttpRequest.BodyPublishers.ofString(
                        json.writeValueAsString(Map.of("branchId", Long.toString(branch)))))
                .build(),
            HttpResponse.BodyHandlers.ofString());
    if (selected.statusCode() != 200
        || !selected.body().contains("GESTIONAR_USUARIOS")
        || !selected.body().contains("VER_MARGENES_UTILIDAD"))
      throw new IllegalStateException("No se confirmaron los permisos completos del dueño.");
    if (get(client, base + "/api/v1/admin/users/options").statusCode() != 200)
      throw new IllegalStateException("No se confirmo el acceso a la administracion de personas.");
    var anonymous =
        HttpClient.newHttpClient()
            .send(
                HttpRequest.newBuilder(URI.create(base + "/api/v1/admin/users/options"))
                    .timeout(Duration.ofSeconds(15))
                    .GET()
                    .build(),
                HttpResponse.BodyHandlers.discarding());
    if (anonymous.statusCode() != 401)
      throw new IllegalStateException("Revisar el acceso anonimo a administracion.");
  }

  private static HttpResponse<String> get(HttpClient client, String url) throws Exception {
    return client.send(
        HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(15)).GET().build(),
        HttpResponse.BodyHandlers.ofString());
  }
}
