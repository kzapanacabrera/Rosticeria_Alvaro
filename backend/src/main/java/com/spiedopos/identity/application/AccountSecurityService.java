package com.spiedopos.identity.application;

import com.spiedopos.identity.application.port.*;
import com.spiedopos.identity.domain.AccountSecurity.*;
import com.spiedopos.platform.api.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.util.*;

public final class AccountSecurityService {
  private final AccountSecurityStore store;
  private final PasswordHasher passwords;
  private final RecoveryCodes codes;
  private final Clock clock;
  private final String suggestedEmail;

  public AccountSecurityService(
      AccountSecurityStore store,
      PasswordHasher passwords,
      RecoveryCodes codes,
      Clock clock,
      String suggestedEmail) {
    this.store = store;
    this.passwords = passwords;
    this.codes = codes;
    this.clock = clock;
    this.suggestedEmail = suggestedEmail;
  }

  private Owner owner(long id) {
    return store
        .owner(id)
        .orElseThrow(
            () -> new AccessDenied("Esta opción está disponible para la cuenta administradora."));
  }

  public Profile profile(long id) {
    var owner = owner(id);
    return new Profile(
        owner.username(),
        owner.fullName(),
        owner.email(),
        owner.verifiedAt(),
        codes.ready(),
        suggestedEmail);
  }

  public boolean mailReady() {
    return codes.ready();
  }

  private void sensitiveLimit(long id) {
    if (!store.takeLimit("auth:" + codes.fingerprint(Long.toString(id)), 8, 60, 0))
      throw BusinessException.invalid(
          "Has hecho varios intentos. Espera un minuto y vuelve a intentarlo.");
  }

  private void prove(Owner owner, String password) {
    if (password == null
        || password.length() > 128
        || password.getBytes(StandardCharsets.UTF_8).length > 72
        || !passwords.matches(password, owner.passwordHash()))
      throw BusinessException.invalid("Tu contraseña actual no coincide.");
  }

  public void changePassword(long id, PasswordChange input) {
    var account = owner(id);
    sensitiveLimit(id);
    prove(account, input.currentPassword());
    UserManagementService.validatePassword(input.password());
    if (!store.changePassword(account, passwords.encode(input.password())))
      throw BusinessException.conflict();
  }

  public Requested requestVerification(long id, VerifyRequest input) {
    var account = owner(id);
    sensitiveLimit(id);
    prove(account, input.currentPassword());
    var key = key(input.requestId());
    var email = email(input.email());
    if (!codes.ready())
      throw BusinessException.invalid(
          "El envío de correo aún no está configurado. Completa la configuración privada de Gmail.");
    if (!store.takeLimit("send:" + codes.fingerprint(Long.toString(id)), 3, 3600, 60))
      throw BusinessException.invalid(
          "Espera un minuto entre códigos. Puedes solicitar hasta tres por hora.");
    if (!store.createCode(account, code(account, key, "VERIFICAR_CORREO", email)))
      throw BusinessException.conflict();
    return new Requested(
        key, "Te enviaremos un código al correo indicado. Revisa también spam.", 600);
  }

  public void verifyEmail(long id, ConfirmCode input) {
    owner(id);
    codeText(input.code());
    if (!store.verifyEmail(id, key(input.requestId()), input.code())) throw invalidCode();
  }

  public Requested requestRecovery(RecoveryRequest input, String remoteAddress) {
    UUID key = key(input.requestId());
    String username = Values.text(input.username(), 50, "Usuario").toLowerCase(Locale.ROOT),
        email = email(input.email());
    boolean limited = !store.takeLimit("ip-send:" + codes.fingerprint(remoteAddress), 30, 3600, 2);
    if (!limited && codes.ready()) {
      var account = store.recoveryOwner(username, email);
      if (account.isPresent()
          && store.takeLimit(
              "send:" + codes.fingerprint(Long.toString(account.get().id())), 3, 3600, 60))
        store.createCode(account.get(), code(account.get(), key, "RECUPERAR_CLAVE", email));
    }
    return new Requested(key, com.spiedopos.identity.domain.AccountSecurity.GENERIC, 600);
  }

  public void reset(ResetRequest input, String remoteAddress) {
    var id = key(input.requestId());
    codeText(input.code());
    UserManagementService.validatePassword(input.password());
    if (!store.takeLimit("ip-reset:" + codes.fingerprint(remoteAddress), 60, 3600, 0))
      throw invalidCode();
    if (!store.resetPassword(id, input.code(), passwords.encode(input.password())))
      throw invalidCode();
  }

  private Code code(Owner account, UUID id, String purpose, String email) {
    String value = codes.generate();
    return new Code(
        id,
        account.id(),
        purpose,
        email,
        codes.mac(id, purpose, value),
        account.version(),
        codes.encrypt(id, email, value),
        clock.instant().plusSeconds(600));
  }

  private BusinessException invalidCode() {
    return BusinessException.invalid(
        "El código no es válido, venció o ya se usó. Revisa los seis números o solicita uno nuevo.");
  }

  private void codeText(String value) {
    if (value == null || value.length() > 32) throw invalidCode();
  }

  private String email(String value) {
    String email = Values.text(value, 150, "Correo electrónico").toLowerCase(Locale.ROOT);
    if (!email.matches(
        "[a-z0-9.!#$%&'*+/=?^_`{|}~-]+@[a-z0-9](?:[a-z0-9.-]*[a-z0-9])?\\.[a-z]{2,63}"))
      throw BusinessException.invalid("Escribe una dirección de correo válida.");
    return email;
  }

  private UUID key(String value) {
    try {
      var key = UUID.fromString(value);
      if (key.version() != 4 || !key.toString().equals(value)) throw new IllegalArgumentException();
      return key;
    } catch (Exception ex) {
      throw BusinessException.invalid(
          "Vuelve a abrir este formulario para identificar la solicitud.");
    }
  }
}
