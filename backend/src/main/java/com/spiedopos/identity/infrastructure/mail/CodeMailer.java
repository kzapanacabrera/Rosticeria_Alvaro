package com.spiedopos.identity.infrastructure.mail;

public interface CodeMailer {
  boolean ready();

  void send(String email, String code, String purpose);
}
