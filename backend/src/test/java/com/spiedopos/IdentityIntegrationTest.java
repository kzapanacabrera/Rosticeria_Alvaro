package com.spiedopos;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.spiedopos.support.TestDatabase;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.util.UUID;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.*;

@SpringBootTest
@AutoConfigureMockMvc
class IdentityIntegrationTest {
  static final java.util.concurrent.atomic.AtomicLong USER_IDS =
      new java.util.concurrent.atomic.AtomicLong(9007199254740992L);
  static final EmbeddedPostgres PG = TestDatabase.start();

  @DynamicPropertySource
  static void database(DynamicPropertyRegistry r) {
    r.add("spring.datasource.url", () -> PG.getJdbcUrl("postgres", "postgres"));
    r.add("spring.datasource.username", () -> "postgres");
    r.add("spring.datasource.password", () -> "postgres");
    r.add("spiedo.security.allowed-origins", () -> "http://127.0.0.1:5173");
  }

  @AfterAll
  static void close() throws Exception {
    PG.close();
  }

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired PasswordEncoder passwords;
  @Autowired ObjectMapper json;
  String username, password;
  long userId, branchId, otherBranch;

  record Access(MockHttpSession session, String csrf) {}

  @BeforeEach
  void fixture() {
    String suffix = UUID.randomUUID().toString().substring(0, 8);
    username = "caja-" + suffix;
    password = UUID.randomUUID().toString();
    long company =
        jdbc.queryForObject(
            "INSERT INTO empresa(razon_social,nombre_comercial,nit_ci,direccion_legal) VALUES('Prueba','Prueba',?,'Prueba') RETURNING id",
            Long.class,
            "TEST-" + suffix);
    branchId =
        jdbc.queryForObject(
            "INSERT INTO sucursales(empresa_id,codigo,nombre,direccion) VALUES(?,'C','Central','Prueba') RETURNING id",
            Long.class,
            company);
    otherBranch =
        jdbc.queryForObject(
            "INSERT INTO sucursales(empresa_id,codigo,nombre,direccion) VALUES(?,'O','Otra sucursal','Prueba') RETURNING id",
            Long.class,
            company);
    userId =
        jdbc.queryForObject(
            "INSERT INTO usuarios(id,nombre_completo,usuario,clave_hash) OVERRIDING SYSTEM VALUE VALUES(?,'Persona de prueba',?,?) RETURNING id",
            Long.class,
            USER_IDS.incrementAndGet(),
            username,
            passwords.encode(password));
    jdbc.update(
        "INSERT INTO usuario_sucursales(usuario_id,sucursal_id,rol_id) SELECT ?,?,id FROM roles WHERE codigo='CAJERO'",
        userId,
        branchId);
  }

  Access csrf(MockHttpSession session) throws Exception {
    var req = get("/api/v1/auth/csrf");
    if (session != null) req.session(session);
    var result = mvc.perform(req).andExpect(status().isOk()).andReturn();
    return new Access(
        (MockHttpSession) result.getRequest().getSession(),
        json.readTree(result.getResponse().getContentAsString()).get("token").asText());
  }

  @Test
  void foreignOriginAndNonStringIdsAreRejected() throws Exception {
    mvc.perform(get("/api/v1/auth/csrf").header("Origin", "http://127.0.0.1:5173"))
        .andExpect(status().isOk())
        .andExpect(header().string("Access-Control-Allow-Origin", "http://127.0.0.1:5173"))
        .andExpect(header().string("Access-Control-Allow-Credentials", "true"));
    mvc.perform(get("/api/v1/auth/csrf").header("Origin", "https://ajeno.example"))
        .andExpect(status().isForbidden());
    var access = login();
    mvc.perform(
            post("/api/v1/auth/branch")
                .session(access.session())
                .header("X-CSRF-TOKEN", access.csrf())
                .contentType("application/json")
                .content("{\"branchId\":" + branchId + "}"))
        .andExpect(status().isBadRequest());
    mvc.perform(
            post("/api/v1/auth/branch")
                .session(access.session())
                .header("X-CSRF-TOKEN", access.csrf())
                .contentType("application/json")
                .content("{\"branchId\":\"9999999999999999999\"}"))
        .andExpect(status().isBadRequest());
  }

  Access login() throws Exception {
    var before = csrf(null);
    mvc.perform(
            post("/api/v1/auth/login")
                .session(before.session())
                .header("X-CSRF-TOKEN", before.csrf())
                .param("username", username)
                .param("password", password))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.user.id").value(Long.toString(userId)))
        .andExpect(jsonPath("$.activeBranch.id").value(Long.toString(branchId)))
        .andExpect(jsonPath("$.user.passwordHash").doesNotExist());
    return csrf(before.session());
  }

  @Test
  void anonymousRequestsAndCsrfAreEnforced() throws Exception {
    mvc.perform(get("/api/v1/auth/me")).andExpect(status().isUnauthorized());
    mvc.perform(post("/api/v1/auth/login").param("username", username).param("password", password))
        .andExpect(status().isForbidden());
  }

  @Test
  void loginRotatesSessionAndDoesNotExposeCredentials() throws Exception {
    var before = csrf(null);
    String oldId = before.session().getId();
    var result =
        mvc.perform(
                post("/api/v1/auth/login")
                    .session(before.session())
                    .header("X-CSRF-TOKEN", before.csrf())
                    .param("username", username.toUpperCase())
                    .param("password", password))
            .andExpect(status().isOk())
            .andReturn();
    assertThat(before.session().getId()).isNotEqualTo(oldId);
    assertThat(result.getResponse().getContentAsString())
        .doesNotContain("clave_hash", "password", passwords.encode(password));
    assertThat(
            jdbc.queryForObject(
                "SELECT ultimo_acceso IS NOT NULL FROM usuarios WHERE id=?", Boolean.class, userId))
        .isTrue();
  }

  @Test
  void wrongAndInactiveCredentialsUseSameMessage() throws Exception {
    var access = csrf(null);
    String wrong =
        mvc.perform(
                post("/api/v1/auth/login")
                    .session(access.session())
                    .header("X-CSRF-TOKEN", access.csrf())
                    .param("username", username)
                    .param("password", "incorrecta"))
            .andExpect(status().isUnauthorized())
            .andReturn()
            .getResponse()
            .getContentAsString();
    jdbc.update("UPDATE usuarios SET activo=false WHERE id=?", userId);
    String inactive =
        mvc.perform(
                post("/api/v1/auth/login")
                    .session(access.session())
                    .header("X-CSRF-TOKEN", access.csrf())
                    .param("username", username)
                    .param("password", password))
            .andExpect(status().isUnauthorized())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(json.readTree(wrong).get("detail")).isEqualTo(json.readTree(inactive).get("detail"));
  }

  @Test
  void cannotSelectAnotherBranchOrUseRemovedAssignment() throws Exception {
    var access = login();
    mvc.perform(
            post("/api/v1/auth/branch")
                .session(access.session())
                .header("X-CSRF-TOKEN", access.csrf())
                .contentType("application/json")
                .content("{\"branchId\":\"" + otherBranch + "\"}"))
        .andExpect(status().isForbidden());
    jdbc.update("UPDATE usuario_sucursales SET activo=false WHERE usuario_id=?", userId);
    mvc.perform(get("/api/v1/workspace").session(access.session()))
        .andExpect(status().isForbidden());
  }

  @Test
  void cashierHomeHasNoFinancialDataAndLegacyModulesAreNotExposed() throws Exception {
    var access = login();
    var body =
        mvc.perform(get("/api/v1/workspace").session(access.session()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.title").value("Listo para atender"))
            .andExpect(jsonPath("$.tasks[0].available").value(true))
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(body).doesNotContain("costo", "saldo_teorico", "margen", "rentabilidad");
    mvc.perform(get("/api/v1/hardware/printer/status").session(access.session()))
        .andExpect(status().isForbidden());
    mvc.perform(get("/api/v1/orders").session(access.session())).andExpect(status().isForbidden());
  }

  @Test
  void disabledUserLosesExistingSession() throws Exception {
    var access = login();
    jdbc.update("UPDATE usuarios SET activo=false WHERE id=?", userId);
    mvc.perform(get("/api/v1/auth/me").session(access.session()))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void logoutInvalidatesSessionAndRequiresCsrf() throws Exception {
    var access = login();
    mvc.perform(post("/api/v1/auth/logout").session(access.session()))
        .andExpect(status().isForbidden());
    mvc.perform(
            post("/api/v1/auth/logout")
                .session(access.session())
                .header("X-CSRF-TOKEN", access.csrf()))
        .andExpect(status().isNoContent());
    assertThat(access.session().isInvalid()).isTrue();
    mvc.perform(get("/api/v1/auth/me")).andExpect(status().isUnauthorized());
  }

  @Test
  void ownerChoosesAmongAssignedBranchesAndPermissionsRefresh() throws Exception {
    jdbc.update(
        "UPDATE usuario_sucursales SET rol_id=(SELECT id FROM roles WHERE codigo='ADMIN') WHERE usuario_id=?",
        userId);
    jdbc.update(
        "INSERT INTO usuario_sucursales(usuario_id,sucursal_id,rol_id) SELECT ?,?,id FROM roles WHERE codigo='ADMIN'",
        userId,
        otherBranch);
    var before = csrf(null);
    mvc.perform(
            post("/api/v1/auth/login")
                .session(before.session())
                .header("X-CSRF-TOKEN", before.csrf())
                .param("username", username)
                .param("password", password))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.activeBranch").isEmpty());
    var access = csrf(before.session());
    mvc.perform(get("/api/v1/workspace").session(access.session()))
        .andExpect(status().isForbidden());
    mvc.perform(
            post("/api/v1/auth/branch")
                .session(access.session())
                .header("X-CSRF-TOKEN", access.csrf())
                .contentType("application/json")
                .content("{\"branchId\":\"" + otherBranch + "\"}"))
        .andExpect(status().isOk());
    mvc.perform(get("/api/v1/workspace").session(access.session()))
        .andExpect(jsonPath("$.title").value("Tu negocio, a mano"));
    jdbc.update(
        "UPDATE usuario_sucursales SET rol_id=(SELECT id FROM roles WHERE codigo='CAJERO') WHERE usuario_id=? AND sucursal_id=?",
        userId,
        otherBranch);
    mvc.perform(get("/api/v1/workspace").session(access.session()))
        .andExpect(jsonPath("$.title").value("Listo para atender"));
  }
}
