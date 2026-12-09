package com.spiedopos.identity.domain;

public record Account(
    long id,
    String username,
    String fullName,
    String passwordHash,
    boolean active,
    long accessVersion) {
  @Override
  public String toString() {
    return "Account[id=" + id + ", credenciales ocultas]";
  }
}
