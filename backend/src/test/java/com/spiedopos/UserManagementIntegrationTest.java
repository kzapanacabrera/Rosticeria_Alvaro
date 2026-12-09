package com.spiedopos;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.spiedopos.identity.application.UserManagementService;
import com.spiedopos.identity.domain.UserManagement.*;
import com.spiedopos.platform.api.BusinessException;
import com.spiedopos.support.TestDatabase;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.*;

@SpringBootTest
@AutoConfigureMockMvc
class UserManagementIntegrationTest {
  static final EmbeddedPostgres PG = TestDatabase.start();
  static final AtomicLong USER_IDS = new AtomicLong(9007199254741000L);

  @DynamicPropertySource
  static void database(DynamicPropertyRegistry r) {
    r.add("spring.datasource.url", () -> PG.getJdbcUrl("postgres", "postgres"));
    r.add("spring.datasource.username", () -> "postgres");
    r.add("spring.datasource.password", () -> "postgres");
  }

  @AfterAll
  static void close() throws Exception {
    PG.close();
  }

  @Autowired JdbcTemplate jdbc;
  @Autowired UserManagementService users;
  @Autowired MockMvc mvc;
  @Autowired ObjectMapper json;
  @Autowired PasswordEncoder passwords;
  long owner, cashier, branch, other, cashRole, adminRole, managerRole;
  String ownerName, cashierName, password, suffix;

  @BeforeEach
  void fixture() {
    suffix = UUID.randomUUID().toString().substring(0, 8);
    password = UUID.randomUUID().toString();
    ownerName = "duena-" + suffix;
    cashierName = "caja-" + suffix;
    long company =
        jdbc.queryForObject(
            "INSERT INTO empresa(razon_social,nombre_comercial,nit_ci,direccion_legal) VALUES('Prueba','Prueba',?,'Prueba') RETURNING id",
            Long.class,
            suffix);
    branch =
        jdbc.queryForObject(
            "INSERT INTO sucursales(empresa_id,codigo,nombre,direccion) VALUES(?,'C','Central','Prueba') RETURNING id",
            Long.class,
            company);
    other =
        jdbc.queryForObject(
            "INSERT INTO sucursales(empresa_id,codigo,nombre,direccion) VALUES(?,'O','Otra','Prueba') RETURNING id",
            Long.class,
            company);
    owner = USER_IDS.incrementAndGet();
    jdbc.update(
        "INSERT INTO usuarios(id,nombre_completo,usuario,clave_hash) OVERRIDING SYSTEM VALUE VALUES(?,'Dueña de prueba',?,?)",
        owner,
        ownerName,
        passwords.encode(password));
    cashier =
        jdbc.queryForObject(
            "INSERT INTO usuarios(nombre_completo,usuario,clave_hash) VALUES('Caja de prueba',?,?) RETURNING id",
            Long.class,
            cashierName,
            passwords.encode(password));
    adminRole = role("ADMIN");
    cashRole = role("CAJERO");
    managerRole = role("GERENTE");
    jdbc.update(
        "INSERT INTO usuario_sucursales(usuario_id,sucursal_id,rol_id) SELECT ?,id,? FROM sucursales",
        owner,
        adminRole);
    jdbc.update(
        "INSERT INTO usuario_sucursales(usuario_id,sucursal_id,rol_id) VALUES(?,?,?)",
        cashier,
        branch,
        cashRole);
  }

  long role(String code) {
    return jdbc.queryForObject("SELECT id FROM roles WHERE codigo=?", Long.class, code);
  }

  ProfileInput profile(
      String name, String username, boolean active, String revision, long role, long... branches) {
    return new ProfileInput(
        name,
        username,
        active,
        revision,
        Arrays.stream(branches)
            .mapToObj(id -> new AssignmentInput(Long.toString(id), Long.toString(role)))
            .toList());
  }

  record Access(MockHttpSession session, String csrf) {}

  Access csrf(MockHttpSession session) throws Exception {
    var req = get("/api/v1/auth/csrf");
    if (session != null) req.session(session);
    var result = mvc.perform(req).andExpect(status().isOk()).andReturn();
    return new Access(
        (MockHttpSession) result.getRequest().getSession(),
        json.readTree(result.getResponse().getContentAsString()).get("token").asText());
  }

  Access login(String username, String secret, long selected) throws Exception {
    var start = csrf(null);
    mvc.perform(
            post("/api/v1/auth/login")
                .session(start.session())
                .header("X-CSRF-TOKEN", start.csrf())
                .param("username", username)
                .param("password", secret))
        .andExpect(status().isOk());
    var access = csrf(start.session());
    mvc.perform(
            post("/api/v1/auth/branch")
                .session(access.session())
                .header("X-CSRF-TOKEN", access.csrf())
                .contentType("application/json")
                .content("{\"branchId\":\"" + selected + "\"}"))
        .andExpect(status().isOk());
    return access;
  }

  org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder body(
      org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
      Access access,
      Object input)
      throws Exception {
    return request
        .session(access.session())
        .header("X-CSRF-TOKEN", access.csrf())
        .contentType("application/json")
        .content(json.writeValueAsString(input));
  }

  @Test
  void onlyGlobalAdministratorCanListCreateOrChooseBranches() throws Exception {
    mvc.perform(get("/api/v1/admin/users")).andExpect(status().isUnauthorized());
    var cash = login(cashierName, password, branch);
    mvc.perform(get("/api/v1/admin/users/options").session(cash.session()))
        .andExpect(status().isForbidden());
    mvc.perform(
            body(
                post("/api/v1/admin/users"),
                cash,
                new CreateInput(
                    profile("Persona", "persona-" + suffix, true, null, cashRole, branch),
                    UUID.randomUUID().toString())))
        .andExpect(status().isForbidden());
    jdbc.update(
        "UPDATE usuario_sucursales SET activo=false WHERE usuario_id=? AND sucursal_id=?",
        owner,
        other);
    var limited = login(ownerName, password, branch);
    mvc.perform(get("/api/v1/admin/users").session(limited.session()))
        .andExpect(status().isForbidden());
    var home =
        mvc.perform(get("/api/v1/workspace").session(limited.session()))
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(home).doesNotContain("Usuarios y accesos");
  }

  @Test
  void createsHashedAccessWithStringIdsAndNoSecretsInResponseOrAudit() throws Exception {
    var admin = login(ownerName, password, branch);
    String secret = " " + UUID.randomUUID() + " ";
    var result =
        mvc.perform(
                body(
                    post("/api/v1/admin/users"),
                    admin,
                    new CreateInput(
                        profile(
                            " María de prueba ",
                            " Nuevo-" + suffix.toUpperCase(Locale.ROOT) + " ",
                            true,
                            null,
                            cashRole,
                            branch),
                        secret)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.id").isString())
            .andExpect(jsonPath("$.revision").value("0"))
            .andExpect(jsonPath("$.fullName").value("María de prueba"))
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(result).doesNotContain("clave_hash", "passwordHash", "password", secret);
    var user = json.readTree(result);
    long id = Long.parseLong(user.get("id").asText());
    String hash =
        jdbc.queryForObject("SELECT clave_hash FROM usuarios WHERE id=?", String.class, id);
    assertThat(passwords.matches(secret, hash)).isTrue();
    assertThat(passwords.matches(secret.trim(), hash)).isFalse();
    String audit =
        jdbc.queryForObject(
            "SELECT datos_nuevos::text FROM registro_eventos_auditoria WHERE tabla_afectada='usuarios' AND registro_id=? ORDER BY id DESC LIMIT 1",
            String.class,
            Long.toString(id));
    assertThat(audit).doesNotContain(secret, hash, "clave_hash", "passwordHash");
    assertThat(
            jdbc.queryForObject(
                "SELECT usuario_id FROM registro_eventos_auditoria WHERE tabla_afectada='usuarios' AND registro_id=? ORDER BY id DESC LIMIT 1",
                Long.class,
                Long.toString(id)))
        .isEqualTo(owner);
    login(user.get("username").asText(), secret, branch);
    mvc.perform(get("/api/v1/admin/users/options").session(admin.session()))
        .andExpect(jsonPath("$.currentUserId").value(Long.toString(owner)));
  }

  @Test
  void retiredKitchenRoleIsNotOfferedOrAcceptedAndCannotProvideAccess() throws Exception {
    var admin = login(ownerName, password, branch);
    var options = users.options(owner, branch);
    assertThat(options.roles()).extracting(Role::code).doesNotContain("COCINA");
    long kitchenRole = role("COCINA");
    long count = jdbc.queryForObject("SELECT count(*) FROM usuarios", Long.class);
    mvc.perform(
            body(
                post("/api/v1/admin/users"),
                admin,
                new CreateInput(
                    profile("Persona", "retirado-" + suffix, true, null, kitchenRole, branch),
                    password)))
        .andExpect(status().isBadRequest());
    assertThat(jdbc.queryForObject("SELECT count(*) FROM usuarios", Long.class)).isEqualTo(count);
    var original = users.get(owner, branch, cashier);
    mvc.perform(
            body(
                put("/api/v1/admin/users/" + cashier),
                admin,
                profile(
                    "Caja de prueba",
                    cashierName,
                    true,
                    Long.toString(original.revision()),
                    kitchenRole,
                    branch)))
        .andExpect(status().isBadRequest());
    assertThat(users.get(owner, branch, cashier).revision()).isEqualTo(original.revision());
    // Incluso un vínculo legado insertado fuera de la aplicación no concede acceso.
    jdbc.update("UPDATE usuario_sucursales SET rol_id=? WHERE usuario_id=?", kitchenRole, cashier);
    var start = csrf(null);
    mvc.perform(
            post("/api/v1/auth/login")
                .session(start.session())
                .header("X-CSRF-TOKEN", start.csrf())
                .param("username", cashierName)
                .param("password", password))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void deletingAUserDisablesAccessRevokesSessionsAndKeepsAssignmentsAndSafeAudit()
      throws Exception {
    var cash = login(cashierName, password, branch);
    var admin = login(ownerName, password, branch);
    var assignments =
        jdbc.queryForList(
            "SELECT * FROM usuario_sucursales WHERE usuario_id=? ORDER BY sucursal_id", cashier);
    String hash =
        jdbc.queryForObject("SELECT clave_hash FROM usuarios WHERE id=?", String.class, cashier);
    String url = "/api/v1/admin/users/" + cashier;
    mvc.perform(delete(url).session(admin.session()).param("revision", "0"))
        .andExpect(status().isForbidden());
    mvc.perform(
            delete(url)
                .session(admin.session())
                .header("X-CSRF-TOKEN", admin.csrf())
                .param("revision", "1"))
        .andExpect(status().isConflict());
    mvc.perform(
            delete(url)
                .session(admin.session())
                .header("X-CSRF-TOKEN", admin.csrf())
                .param("revision", "0"))
        .andExpect(status().isNoContent());
    mvc.perform(
            delete(url)
                .session(admin.session())
                .header("X-CSRF-TOKEN", admin.csrf())
                .param("revision", "0"))
        .andExpect(status().isNoContent());
    mvc.perform(get("/api/v1/auth/me").session(cash.session()))
        .andExpect(status().isUnauthorized());
    mvc.perform(get("/api/v1/admin/users").session(admin.session()).param("q", cashierName))
        .andExpect(jsonPath("$.total").value("0"));
    mvc.perform(
            get("/api/v1/admin/users")
                .session(admin.session())
                .param("q", cashierName)
                .param("includeInactive", "true"))
        .andExpect(jsonPath("$.items[0].active").value(false));
    assertThat(
            jdbc.queryForList(
                "SELECT * FROM usuario_sucursales WHERE usuario_id=? ORDER BY sucursal_id",
                cashier))
        .isEqualTo(assignments);
    assertThat(
            jdbc.queryForObject(
                "SELECT clave_hash FROM usuarios WHERE id=?", String.class, cashier))
        .isEqualTo(hash);
    String audit =
        jdbc.queryForObject(
            "SELECT datos_nuevos::text FROM registro_eventos_auditoria WHERE tabla_afectada='usuarios' AND registro_id=? ORDER BY id DESC LIMIT 1",
            String.class,
            Long.toString(cashier));
    assertThat(audit).doesNotContain(hash, password, "clave_hash");
    assertThat(users.get(owner, branch, cashier).revision()).isEqualTo(1);
  }

  @Test
  void deletingSelfOrAnotherUserWithoutPermissionIsDenied() throws Exception {
    var admin = login(ownerName, password, branch);
    mvc.perform(
            delete("/api/v1/admin/users/" + owner)
                .session(admin.session())
                .header("X-CSRF-TOKEN", admin.csrf())
                .param("revision", "0"))
        .andExpect(status().isBadRequest());
    var cash = login(cashierName, password, branch);
    mvc.perform(
            delete("/api/v1/admin/users/" + owner)
                .session(cash.session())
                .header("X-CSRF-TOKEN", cash.csrf())
                .param("revision", "0"))
        .andExpect(status().isForbidden());
    assertThat(users.get(owner, branch, owner).active()).isTrue();
  }

  @Test
  void duplicateUsernameAndInvalidReferencesDoNotCreatePartialUsers() {
    String name = "persona-" + suffix;
    var input = profile("Persona", name, true, null, cashRole, branch);
    users.create(owner, branch, new CreateInput(input, UUID.randomUUID().toString()));
    long count = jdbc.queryForObject("SELECT count(*) FROM usuarios", Long.class);
    assertThatThrownBy(
            () ->
                users.create(
                    owner,
                    branch,
                    new CreateInput(
                        profile(
                            "Otra", name.toUpperCase(Locale.ROOT), true, null, cashRole, branch),
                        UUID.randomUUID().toString())))
        .isInstanceOf(BusinessException.class);
    assertThatThrownBy(
            () ->
                users.create(
                    owner,
                    branch,
                    new CreateInput(
                        profile("Otra", "otra-" + suffix, true, null, cashRole, Long.MAX_VALUE),
                        UUID.randomUUID().toString())))
        .isInstanceOf(BusinessException.class);
    assertThat(jdbc.queryForObject("SELECT count(*) FROM usuarios", Long.class)).isEqualTo(count);
  }

  @Test
  void requiresCsrfAndRejectsWeakOversizedOrNumericCredentials() throws Exception {
    var admin = login(ownerName, password, branch);
    var input = profile("Persona", "persona-" + suffix, true, null, cashRole, branch);
    mvc.perform(
            post("/api/v1/admin/users")
                .session(admin.session())
                .contentType("application/json")
                .content("{}"))
        .andExpect(status().isForbidden());
    for (String secret :
        List.of("corta", "á".repeat(40), "a".repeat(73), "clave-con-nulo-" + '\0' + "extra"))
      mvc.perform(body(post("/api/v1/admin/users"), admin, new CreateInput(input, secret)))
          .andExpect(status().isBadRequest());
    mvc.perform(
            post("/api/v1/admin/users")
                .session(admin.session())
                .header("X-CSRF-TOKEN", admin.csrf())
                .contentType("application/json")
                .content(
                    "{\"profile\":{\"fullName\":\"Persona\",\"username\":\"persona\",\"active\":true,\"assignments\":[{\"branchId\":1,\"roleId\":\"1\"}]},\"password\":123456789012345}"))
        .andExpect(status().isBadRequest());
  }

  @Test
  void passwordResetRevokesOldSessionsAndOldPassword() throws Exception {
    var cash = login(cashierName, password, branch);
    var admin = login(ownerName, password, branch);
    String next = UUID.randomUUID().toString();
    mvc.perform(
            body(
                post("/api/v1/admin/users/" + cashier + "/password"),
                admin,
                new PasswordInput("0", next, null)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.revision").value("1"));
    mvc.perform(get("/api/v1/auth/me").session(cash.session()))
        .andExpect(status().isUnauthorized());
    var token = csrf(null);
    mvc.perform(
            post("/api/v1/auth/login")
                .session(token.session())
                .header("X-CSRF-TOKEN", token.csrf())
                .param("username", cashierName)
                .param("password", password))
        .andExpect(status().isUnauthorized());
    login(cashierName, next, branch);
    mvc.perform(get("/api/v1/admin/users").session(admin.session())).andExpect(status().isOk());
  }

  @Test
  void ownPasswordRequiresCurrentSecretAndEndsOwnSession() throws Exception {
    var admin = login(ownerName, password, branch);
    String next = UUID.randomUUID().toString();
    mvc.perform(
            body(
                post("/api/v1/admin/users/" + owner + "/password"),
                admin,
                new PasswordInput("0", next, "incorrecta")))
        .andExpect(status().isBadRequest());
    mvc.perform(get("/api/v1/auth/me").session(admin.session())).andExpect(status().isOk());
    mvc.perform(
            body(
                post("/api/v1/admin/users/" + owner + "/password"),
                admin,
                new PasswordInput("0", next, password)))
        .andExpect(status().isOk());
    mvc.perform(get("/api/v1/auth/me").session(admin.session()))
        .andExpect(status().isUnauthorized());
    login(ownerName, next, branch);
  }

  @Test
  void reassignmentPreservesOldLinkAndRefreshesWorkAfterSignIn() throws Exception {
    var cash = login(cashierName, password, branch);
    var admin = login(ownerName, password, branch);
    mvc.perform(
            body(
                put("/api/v1/admin/users/" + cashier),
                admin,
                profile("Nueva supervisora", cashierName, true, "0", managerRole, other)))
        .andExpect(status().isOk());
    mvc.perform(get("/api/v1/auth/me").session(cash.session()))
        .andExpect(status().isUnauthorized());
    assertThat(
            jdbc.queryForObject(
                "SELECT activo FROM usuario_sucursales WHERE usuario_id=? AND sucursal_id=?",
                Boolean.class,
                cashier,
                branch))
        .isFalse();
    var cook = login(cashierName, password, other);
    mvc.perform(get("/api/v1/workspace").session(cook.session()))
        .andExpect(jsonPath("$.title").value("Listo para atender"));
  }

  @Test
  void lastAdministratorCannotBeDisabledOrLoseBranchWithRollback() throws Exception {
    var admin = login(ownerName, password, branch);
    var original = users.get(owner, branch, owner);
    var ids =
        original.assignments().stream()
            .filter(Assignment::active)
            .mapToLong(Assignment::branchId)
            .toArray();
    mvc.perform(
            body(
                put("/api/v1/admin/users/" + owner),
                admin,
                profile("Cambiar", ownerName, false, "0", adminRole, ids)))
        .andExpect(status().isConflict());
    mvc.perform(
            body(
                put("/api/v1/admin/users/" + owner),
                admin,
                profile("Cambiar", ownerName, true, "0", cashRole, ids)))
        .andExpect(status().isConflict());
    assertThat(users.get(owner, branch, owner).revision()).isZero();
    assertThat(users.get(owner, branch, owner).fullName()).isEqualTo(original.fullName());
    mvc.perform(get("/api/v1/admin/users/options").session(admin.session()))
        .andExpect(status().isOk());
  }

  @Test
  void twoAdministratorsCannotSimultaneouslyRemoveTheLastManagementAccess() throws Exception {
    var ids = users.options(owner, branch).branches().stream().mapToLong(Branch::id).toArray();
    var second =
        users.create(
            owner,
            branch,
            new CreateInput(
                profile("Segunda administradora", "segunda-" + suffix, true, null, adminRole, ids),
                UUID.randomUUID().toString()));
    var barrier = new CyclicBarrier(2);
    var executor = Executors.newFixedThreadPool(2);
    try {
      Callable<Boolean> first =
          () -> {
            barrier.await(10, TimeUnit.SECONDS);
            try {
              users.update(
                  owner, branch, owner, profile("Primera", ownerName, false, "0", adminRole, ids));
              return true;
            } catch (BusinessException ex) {
              return false;
            }
          };
      Callable<Boolean> otherAdmin =
          () -> {
            barrier.await(10, TimeUnit.SECONDS);
            try {
              users.update(
                  second.id(),
                  branch,
                  second.id(),
                  profile("Segunda", second.username(), false, "0", adminRole, ids));
              return true;
            } catch (BusinessException ex) {
              return false;
            }
          };
      var a = executor.submit(first);
      var b = executor.submit(otherAdmin);
      assertThat(List.of(a.get(20, TimeUnit.SECONDS), b.get(20, TimeUnit.SECONDS)))
          .containsExactlyInAnyOrder(true, false);
    } finally {
      executor.shutdownNow();
    }
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM usuarios WHERE id IN (?,?) AND activo",
                Long.class,
                owner,
                second.id()))
        .isEqualTo(1);
  }

  @Test
  void staleEditsAndDisablingInvalidateAccessWithoutDeletingHistory() throws Exception {
    var cash = login(cashierName, password, branch);
    var changed =
        users.update(
            owner,
            branch,
            cashier,
            profile("Nombre actualizado", cashierName, true, "0", cashRole, branch));
    assertThatThrownBy(
            () ->
                users.update(
                    owner,
                    branch,
                    cashier,
                    profile("Sobrescribir", cashierName, true, "0", cashRole, branch)))
        .isInstanceOf(BusinessException.class);
    users.update(
        owner,
        branch,
        cashier,
        profile(
            changed.fullName(),
            cashierName,
            false,
            Long.toString(changed.revision()),
            cashRole,
            branch));
    assertThat(
            jdbc.queryForObject("SELECT activo FROM usuarios WHERE id=?", Boolean.class, cashier))
        .isFalse();
    mvc.perform(get("/api/v1/auth/me").session(cash.session()))
        .andExpect(status().isUnauthorized());
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM usuario_sucursales WHERE usuario_id=?", Long.class, cashier))
        .isPositive();
  }

  @Test
  void ownUsernameChangesRequireNewSignInAndPaginationIsBounded() throws Exception {
    var admin = login(ownerName, password, branch);
    var old = users.get(owner, branch, owner);
    String next = "nuevo-" + suffix;
    var input =
        new ProfileInput(
            "Mi cuenta",
            next,
            true,
            "0",
            old.assignments().stream()
                .filter(Assignment::active)
                .map(
                    a ->
                        new AssignmentInput(Long.toString(a.branchId()), Long.toString(a.roleId())))
                .toList());
    mvc.perform(body(put("/api/v1/admin/users/" + owner), admin, input)).andExpect(status().isOk());
    mvc.perform(get("/api/v1/auth/me").session(admin.session()))
        .andExpect(status().isUnauthorized());
    var again = login(next, password, branch);
    mvc.perform(get("/api/v1/admin/users").session(again.session()).param("size", "1000"))
        .andExpect(status().isBadRequest());
    mvc.perform(
            get("/api/v1/admin/users")
                .session(again.session())
                .param("q", next.toUpperCase(Locale.ROOT)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.total").value("1"));
    mvc.perform(get("/api/v1/admin/users/" + Long.MAX_VALUE).session(again.session()))
        .andExpect(status().isNotFound());
  }
}
