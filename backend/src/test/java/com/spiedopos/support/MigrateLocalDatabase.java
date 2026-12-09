package com.spiedopos.support;

import java.nio.file.*;
import org.flywaydb.core.Flyway;

/** Actualización sin abrir HTTP, sembrar datos, imprimir ni procesar correo. */
public final class MigrateLocalDatabase {
  public static void main(String[] args) throws Exception {
    var settings = LocalConnection.read();
    var backup = Path.of(System.getProperty("spiedo.backup", ""));
    var allowed = Path.of("local-data", "backups").toAbsolutePath().normalize();
    if (!backup.toAbsolutePath().normalize().startsWith(allowed)
        || !Files.isRegularFile(backup)
        || Files.size(backup) < 1)
      throw new IllegalArgumentException(
          "Se requiere el respaldo previo dentro de backend/local-data/backups.");
    var flyway =
        Flyway.configure()
            .dataSource(settings.url(), settings.username(), settings.password())
            .locations("classpath:db/v3")
            .baselineOnMigrate(false)
            .cleanDisabled(true)
            .validateOnMigrate(true)
            .load();
    var result = flyway.migrate();
    flyway.validate();
    System.out.println(
        "Actualizacion persistente terminada: "
            + result.migrationsExecuted
            + " migraciones. No se ejecutaron ventas, correos ni servicios web.");
  }
}
