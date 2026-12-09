package com.spiedopos.support;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;

public final class TestDatabase {
  private TestDatabase() {}

  public static EmbeddedPostgres start() {
    try {
      return EmbeddedPostgres.builder().setServerConfig("listen_addresses", "127.0.0.1").start();
    } catch (Exception ex) {
      throw new IllegalStateException("No se pudo iniciar PostgreSQL 16 aislado para pruebas", ex);
    }
  }
}
