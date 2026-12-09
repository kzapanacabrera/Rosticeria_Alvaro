package com.spiedopos.identity.application;

public class AccessDenied extends RuntimeException {
  public AccessDenied(String message) {
    super(message);
  }
}
