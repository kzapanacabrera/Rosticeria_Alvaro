package com.spiedopos.identity.application.port;

import java.util.UUID;

public interface RecoveryCodes {
  String generate();

  byte[] mac(UUID id, String purpose, String code);

  byte[] encrypt(UUID id, String email, String code);

  String fingerprint(String input);

  boolean ready();
}
