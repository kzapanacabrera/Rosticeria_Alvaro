package com.spiedopos;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.spiedopos.identity.application.AccountSecurityService;
import com.spiedopos.identity.domain.AccountSecurity.*;
import com.spiedopos.identity.infrastructure.mail.*;
import com.spiedopos.platform.api.BusinessException;
import com.spiedopos.support.*;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.*;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
class AccountSecurityIntegrationTest {
  static final EmbeddedPostgres PG = TestDatabase.start();
  static final LocalSmtpInbox SMTP = inbox();
  static final String SECRET =
      Base64.getEncoder().encodeToString(new java.security.SecureRandom().generateSeed(32));

  static LocalSmtpInbox inbox() {
    try {
      return new LocalSmtpInbox(null);
    } catch (Exception ex) {
      throw new IllegalStateException(ex);
    }
  }

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry r) {
    r.add("spring.datasource.url", () -> PG.getJdbcUrl("postgres", "postgres"));
    r.add("spring.datasource.username", () -> "postgres");
    r.add("spring.datasource.password", () -> "postgres");
    r.add("spring.mail.host", () -> "127.0.0.1");
    r.add("spring.mail.port", SMTP::port);
    r.add("spring.mail.username", () -> "sender@example.test");
    r.add("spring.mail.password", () -> SECRET);
    r.add("spring.mail.properties.mail.smtp.auth", () -> false);
    r.add("spring.mail.properties.mail.smtp.starttls.enable", () -> false);
    r.add("spring.mail.properties.mail.smtp.starttls.required", () -> false);
    r.add("spiedo.recovery.mail-enabled", () -> true);
    r.add("spiedo.recovery.from", () -> "sender@example.test");
    r.add("spiedo.recovery.secret", () -> SECRET);
    r.add("spiedo.recovery.worker-enabled", () -> false);
  }

  @AfterAll
  static void stop() throws Exception {
    SMTP.close();
    PG.close();
  }

  @Autowired JdbcTemplate jdbc;
  @Autowired MockMvc mvc;
  @Autowired ObjectMapper json;
  @Autowired PasswordEncoder encoder;
  @Autowired AccountSecurityService service;
  @Autowired MailQueueWorker worker;
  @Autowired MailQueueStore queue;
  long owner, cashier, other, branch;
  String username, cashierName, otherName, password, email;

  @BeforeEach
  void fixture() {
    jdbc.update("DELETE FROM identidad_correo_cola");
    jdbc.update("DELETE FROM identidad_codigos");
    jdbc.update("DELETE FROM identidad_limites");
    String suffix = UUID.randomUUID().toString().substring(0, 8);
    password = UUID.randomUUID().toString();
    username = "owner-" + suffix;
    cashierName = "cash-" + suffix;
    otherName = "other-" + suffix;
    email = "owner-" + suffix + "@example.test";
    long company =
        jdbc.queryForObject(
            "INSERT INTO empresa(razon_social,nombre_comercial,nit_ci,direccion_legal) VALUES('Prueba','Prueba',?,'Prueba') RETURNING id",
            Long.class,
            suffix);
    branch =
        jdbc.queryForObject(
            "INSERT INTO sucursales(empresa_id,codigo,nombre,direccion) VALUES(?,'A','Central','Prueba') RETURNING id",
            Long.class,
            company);
    String hash = encoder.encode(password);
    owner = user(username, hash, "ADMIN");
    cashier = user(cashierName, hash, "CAJERO");
    other = user(otherName, hash, "ADMIN");
  }

  long user(String name, String hash, String role) {
    long id =
        jdbc.queryForObject(
            "INSERT INTO usuarios(nombre_completo,usuario,clave_hash) VALUES(?,?,?) RETURNING id",
            Long.class,
            name,
            name,
            hash);
    jdbc.update(
        "INSERT INTO usuario_sucursales(usuario_id,sucursal_id,rol_id) SELECT ?,?,id FROM roles WHERE codigo=?",
        id,
        branch,
        role);
    return id;
  }

  record Session(MockHttpSession session, String csrf) {}

  Session anonymous() throws Exception {
    var r = mvc.perform(get("/api/v1/auth/csrf")).andReturn();
    return new Session(
        (MockHttpSession) r.getRequest().getSession(),
        json.readTree(r.getResponse().getContentAsString()).get("token").asText());
  }

  Session login(String name, String secret) throws Exception {
    var s = anonymous();
    mvc.perform(
            post("/api/v1/auth/login")
                .session(s.session())
                .header("X-CSRF-TOKEN", s.csrf())
                .param("username", name)
                .param("password", secret))
        .andExpect(status().isOk());
    var r = mvc.perform(get("/api/v1/auth/csrf").session(s.session())).andReturn();
    return new Session(
        s.session(), json.readTree(r.getResponse().getContentAsString()).get("token").asText());
  }

  String code() {
    return SMTP.messages().stream()
        .filter(m -> m.to().equals(email))
        .reduce((a, b) -> b)
        .orElseThrow()
        .code();
  }

  void cooldown() {
    jdbc.update("UPDATE identidad_limites SET ultimo_at=clock_timestamp()-interval '61 seconds'");
  }

  void verifyOwner() {
    var key = UUID.randomUUID().toString();
    service.requestVerification(owner, new VerifyRequest(key, email, password));
    worker.drain();
    service.verifyEmail(owner, new ConfirmCode(key, code()));
    cooldown();
  }

  String requestRecovery() {
    var id = UUID.randomUUID().toString();
    service.requestRecovery(new RecoveryRequest(id, username, email), "local-test");
    worker.drain();
    return id;
  }

  boolean matches(long id, String value) {
    return encoder.matches(
        value, jdbc.queryForObject("SELECT clave_hash FROM usuarios WHERE id=?", String.class, id));
  }

  String newPassword() {
    return "Frase privada " + UUID.randomUUID();
  }

  @Test
  void accountHeaderEndpointRequiresOwnerAndNeverReturnsCredentials() throws Exception {
    mvc.perform(get("/api/v1/account/security")).andExpect(status().isUnauthorized());
    var cash = login(cashierName, password);
    mvc.perform(get("/api/v1/account/security").session(cash.session()))
        .andExpect(status().isForbidden());
    var auth = login(username, password);
    var body =
        mvc.perform(get("/api/v1/account/security").session(auth.session()))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(body).doesNotContain("clave_hash", password, "passwordHash");
    assertThat(json.readTree(body).get("username").asText()).isEqualTo(username);
  }

  @Test
  void changingOwnPasswordChecksCurrentAndRevokesEverySession() throws Exception {
    var first = login(username, password);
    var second = login(username, password);
    String next = newPassword();
    mvc.perform(
            post("/api/v1/account/password")
                .session(first.session())
                .header("X-CSRF-TOKEN", first.csrf())
                .contentType("application/json")
                .content(json.writeValueAsString(new PasswordChange("incorrecta", next))))
        .andExpect(status().isBadRequest());
    assertThat(matches(owner, password)).isTrue();
    mvc.perform(
            post("/api/v1/account/password")
                .session(first.session())
                .header("X-CSRF-TOKEN", first.csrf())
                .contentType("application/json")
                .content(json.writeValueAsString(new PasswordChange(password, next))))
        .andExpect(status().isNoContent());
    mvc.perform(get("/api/v1/auth/me").session(second.session()))
        .andExpect(status().isUnauthorized());
    assertThat(matches(owner, next)).isTrue();
    assertThat(matches(owner, password)).isFalse();
    login(username, next);
    String audit =
        jdbc.queryForObject(
            "SELECT datos_nuevos::text FROM registro_eventos_auditoria WHERE tabla_afectada='usuarios' AND usuario_id=? ORDER BY id DESC LIMIT 1",
            String.class,
            owner);
    assertThat(audit)
        .doesNotContain(next, password, "hash", "codigo_mac")
        .contains("passwordChanged");
  }

  @Test
  void verificationUsesLocalSmtpAndConfirmsEmailOnlyWithTheCode() throws Exception {
    var auth = login(username, password);
    String key = UUID.randomUUID().toString();
    var response =
        mvc.perform(
                post("/api/v1/account/email/request")
                    .session(auth.session())
                    .header("X-CSRF-TOKEN", auth.csrf())
                    .contentType("application/json")
                    .content(json.writeValueAsString(new VerifyRequest(key, email, password))))
            .andExpect(status().isAccepted())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(jdbc.queryForObject("SELECT email FROM usuarios WHERE id=?", String.class, owner))
        .isNull();
    worker.drain();
    assertThat(code().matches("[0-9]{6}")).isTrue();
    assertThat(response).doesNotContain(code());
    assertThat(
            SMTP.messages().stream()
                .filter(m -> m.to().equals(email))
                .findFirst()
                .orElseThrow()
                .from())
        .isEqualTo("sender@example.test");
    mvc.perform(
            post("/api/v1/account/email/confirm")
                .session(auth.session())
                .header("X-CSRF-TOKEN", auth.csrf())
                .contentType("application/json")
                .content(json.writeValueAsString(new ConfirmCode(key, code()))))
        .andExpect(status().isNoContent());
    assertThat(
            jdbc.queryForObject(
                "SELECT email FROM usuarios WHERE id=? AND email_verificado_at IS NOT NULL",
                String.class,
                owner))
        .isEqualTo(email);
    assertThat(
            jdbc.queryForObject(
                "SELECT contenido_cifrado FROM identidad_correo_cola WHERE id=?",
                byte[].class,
                UUID.fromString(key)))
        .isNull();
    mvc.perform(get("/api/v1/auth/me").session(auth.session()))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void resetIsSingleUseAndInvalidatesExistingSessions() throws Exception {
    verifyOwner();
    var auth = login(username, password);
    String key = requestRecovery(), pin = code(), next = newPassword();
    service.reset(new ResetRequest(key, pin, next), "local-test");
    assertThat(matches(owner, next)).isTrue();
    assertThat(matches(owner, password)).isFalse();
    assertThatThrownBy(() -> service.reset(new ResetRequest(key, pin, newPassword()), "local-test"))
        .isInstanceOf(BusinessException.class);
    mvc.perform(get("/api/v1/auth/me").session(auth.session()))
        .andExpect(status().isUnauthorized());
    login(username, next);
  }

  @Test
  void incorrectCodeAttemptsCommitAndStopAfterFive() throws Exception {
    verifyOwner();
    String key = requestRecovery(), actual = code();
    String wrong = actual.equals("000000") ? "111111" : "000000";
    var anonymous = anonymous();
    for (int n = 0; n < 5; n++)
      mvc.perform(
              post("/api/v1/auth/recovery/reset")
                  .session(anonymous.session())
                  .header("X-CSRF-TOKEN", anonymous.csrf())
                  .contentType("application/json")
                  .content(json.writeValueAsString(new ResetRequest(key, wrong, newPassword()))))
          .andExpect(status().isBadRequest());
    assertThat(
            jdbc.queryForObject(
                "SELECT intentos FROM identidad_codigos WHERE id=?",
                Integer.class,
                UUID.fromString(key)))
        .isEqualTo(5);
    assertThatThrownBy(
            () -> service.reset(new ResetRequest(key, actual, newPassword()), "local-test"))
        .isInstanceOf(BusinessException.class);
    assertThat(matches(owner, password)).isTrue();
    login(username, password);
  }

  @Test
  void expiredCodeAndCodeInvalidatedByPasswordChangeCannotReset() {
    verifyOwner();
    String key = requestRecovery(), pin = code();
    jdbc.update(
        "UPDATE identidad_codigos SET creado_at=clock_timestamp()-interval '20 minutes',vence_at=clock_timestamp()-interval '1 minute' WHERE id=?",
        UUID.fromString(key));
    assertThatThrownBy(() -> service.reset(new ResetRequest(key, pin, newPassword()), "local-test"))
        .isInstanceOf(BusinessException.class);
    cooldown();
    String fresh = requestRecovery(), freshPin = code(), next = newPassword();
    service.changePassword(owner, new PasswordChange(password, next));
    assertThatThrownBy(
            () -> service.reset(new ResetRequest(fresh, freshPin, newPassword()), "local-test"))
        .isInstanceOf(BusinessException.class);
    assertThat(matches(owner, next)).isTrue();
  }

  @Test
  void resendInvalidatesOlderCodeAndOnlyNewestWorks() {
    verifyOwner();
    String first = requestRecovery(), old = code();
    cooldown();
    String second = requestRecovery(), current = code();
    assertThatThrownBy(
            () -> service.reset(new ResetRequest(first, old, newPassword()), "local-test"))
        .isInstanceOf(BusinessException.class);
    String next = newPassword();
    service.reset(new ResetRequest(second, current, next), "local-test");
    assertThat(matches(owner, next)).isTrue();
  }

  @Test
  void unknownUnverifiedAndLimitedRequestsHaveSameGenericResponse() throws Exception {
    var anon = anonymous();
    var unverified = new RecoveryRequest(UUID.randomUUID().toString(), username, email);
    String first =
        mvc.perform(
                post("/api/v1/auth/recovery/request")
                    .session(anon.session())
                    .header("X-CSRF-TOKEN", anon.csrf())
                    .contentType("application/json")
                    .content(json.writeValueAsString(unverified)))
            .andExpect(status().isAccepted())
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(jdbc.queryForObject("SELECT count(*) FROM identidad_correo_cola", Long.class))
        .isZero();
    verifyOwner();
    var good =
        service.requestRecovery(
            new RecoveryRequest(UUID.randomUUID().toString(), username, email), "other-ip");
    var limited =
        service.requestRecovery(
            new RecoveryRequest(UUID.randomUUID().toString(), username, email), "other-ip");
    var missing =
        service.requestRecovery(
            new RecoveryRequest(UUID.randomUUID().toString(), "not-existing", email), "new-ip");
    assertThat(good.message())
        .isEqualTo(limited.message())
        .isEqualTo(missing.message())
        .isEqualTo(json.readTree(first).get("message").asText());
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM identidad_codigos WHERE finalidad='RECUPERAR_CLAVE'",
                Long.class))
        .isEqualTo(1);
  }

  @Test
  void csrfAndCurrentPasswordProtectEmailRequests() throws Exception {
    var auth = login(username, password);
    var input = new VerifyRequest(UUID.randomUUID().toString(), email, password);
    mvc.perform(
            post("/api/v1/account/email/request")
                .session(auth.session())
                .contentType("application/json")
                .content(json.writeValueAsString(input)))
        .andExpect(status().isForbidden());
    assertThatThrownBy(
            () ->
                service.requestVerification(
                    owner, new VerifyRequest(input.requestId(), email, "incorrecta")))
        .isInstanceOf(BusinessException.class);
    assertThat(jdbc.queryForObject("SELECT count(*) FROM identidad_correo_cola", Long.class))
        .isZero();
    mvc.perform(post("/api/v1/auth/recovery/reset").contentType("application/json").content("{}"))
        .andExpect(status().isForbidden());
  }

  @Test
  void concurrentCorrectCodesChangePasswordOnlyOnce() throws Exception {
    verifyOwner();
    String key = requestRecovery(), pin = code(), a = newPassword(), b = newPassword();
    var pool = Executors.newFixedThreadPool(2);
    var start = new CountDownLatch(1);
    try {
      var one = pool.submit(() -> attempt(start, key, pin, a));
      var two = pool.submit(() -> attempt(start, key, pin, b));
      start.countDown();
      assertThat(List.of(one.get(20, TimeUnit.SECONDS), two.get(20, TimeUnit.SECONDS)))
          .containsExactlyInAnyOrder(true, false);
      assertThat(matches(owner, a) ^ matches(owner, b)).isTrue();
    } finally {
      pool.shutdownNow();
    }
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM registro_eventos_auditoria WHERE usuario_id=? AND datos_nuevos->>'passwordChanged'='true'",
                Long.class,
                owner))
        .isEqualTo(1);
  }

  boolean attempt(CountDownLatch start, String key, String pin, String password) {
    try {
      start.await();
      service.reset(new ResetRequest(key, pin, password), "parallel-test");
      return true;
    } catch (Exception ex) {
      return false;
    }
  }

  @Test
  void smtpFailureKeepsEncryptedJobForRetryAndDeliveryClearsIt() {
    String key = UUID.randomUUID().toString();
    service.requestVerification(owner, new VerifyRequest(key, email, password));
    assertThat(
            jdbc.queryForObject(
                "SELECT octet_length(contenido_cifrado)>20 FROM identidad_correo_cola WHERE id=?",
                Boolean.class,
                UUID.fromString(key)))
        .isTrue();
    SMTP.rejectNext();
    worker.drain();
    assertThat(
            jdbc.queryForObject(
                "SELECT estado FROM identidad_correo_cola WHERE id=?",
                String.class,
                UUID.fromString(key)))
        .isEqualTo("PENDIENTE");
    jdbc.update(
        "UPDATE identidad_correo_cola SET disponible_at=clock_timestamp()-interval '1 second' WHERE id=?",
        UUID.fromString(key));
    worker.drain();
    assertThat(
            jdbc.queryForObject(
                "SELECT estado FROM identidad_correo_cola WHERE id=?",
                String.class,
                UUID.fromString(key)))
        .isEqualTo("ENVIADO");
    assertThat(
            jdbc.queryForObject(
                "SELECT intentos FROM identidad_correo_cola WHERE id=?",
                Integer.class,
                UUID.fromString(key)))
        .isEqualTo(2);
    assertThat(
            jdbc.queryForObject(
                "SELECT contenido_cifrado FROM identidad_correo_cola WHERE id=?",
                byte[].class,
                UUID.fromString(key)))
        .isNull();
  }

  @Test
  void disabledOwnerAndAnotherOwnerCannotConsumeTheCode() {
    String key = UUID.randomUUID().toString();
    service.requestVerification(owner, new VerifyRequest(key, email, password));
    worker.drain();
    String pin = code();
    assertThatThrownBy(() -> service.verifyEmail(other, new ConfirmCode(key, pin)))
        .isInstanceOf(BusinessException.class);
    service.verifyEmail(owner, new ConfirmCode(key, pin));
    cooldown();
    String reset = requestRecovery(), resetPin = code();
    jdbc.update("UPDATE usuarios SET activo=false WHERE id=?", owner);
    assertThatThrownBy(
            () -> service.reset(new ResetRequest(reset, resetPin, newPassword()), "local-test"))
        .isInstanceOf(BusinessException.class);
    assertThat(matches(owner, password)).isTrue();
  }

  @Test
  void verifiedAddressCannotBeTakenByAnotherOwner() {
    verifyOwner();
    String key = UUID.randomUUID().toString();
    service.requestVerification(other, new VerifyRequest(key, email, password));
    worker.drain();
    assertThatThrownBy(() -> service.verifyEmail(other, new ConfirmCode(key, code())))
        .isInstanceOf(BusinessException.class);
    assertThat(jdbc.queryForObject("SELECT email FROM usuarios WHERE id=?", String.class, other))
        .isNull();
  }

  @Test
  void cleanupRemovesExpiredSecretsWithoutChangingAccounts() {
    var key = UUID.randomUUID();
    service.requestVerification(owner, new VerifyRequest(key.toString(), email, password));
    jdbc.update(
        "UPDATE identidad_codigos SET creado_at=clock_timestamp()-interval '8 days',vence_at=clock_timestamp()-interval '7 days' WHERE id=?",
        key);
    queue.cleanup();
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM identidad_codigos WHERE id=?", Long.class, key))
        .isZero();
    assertThat(
            jdbc.queryForObject(
                "SELECT count(*) FROM identidad_correo_cola WHERE id=?", Long.class, key))
        .isZero();
    assertThat(matches(owner, password)).isTrue();
  }

  @Test
  void passwordRevisionChangedByAnotherFlowCancelsQueuedCodesBeforeDelivery() {
    String key = UUID.randomUUID().toString();
    service.requestVerification(owner, new VerifyRequest(key, email, password));
    jdbc.update("UPDATE usuarios SET version_acceso=version_acceso+1 WHERE id=?", owner);
    worker.drain();
    assertThat(SMTP.messages().stream().filter(m -> m.to().equals(email)).count()).isZero();
    assertThat(
            jdbc.queryForObject(
                "SELECT estado FROM identidad_correo_cola WHERE id=?",
                String.class,
                UUID.fromString(key)))
        .isEqualTo("ERROR");
  }
}
