package com.spiedopos.support;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.sql.*;
import java.util.Properties;

/** Configuracion privada de desarrollo; no consulta las DB_* globales de otros proyectos. */
public record LocalConnection(String url, String username, String password, int port) {
  public static LocalConnection read() throws IOException {
    var values = new Properties();
    try (var reader = Files.newBufferedReader(Path.of(".env"), StandardCharsets.UTF_8)) {
      values.load(reader);
    }
    var result =
        new LocalConnection(
            required(values, "spring.datasource.url"),
            required(values, "spring.datasource.username"),
            required(values, "spring.datasource.password"),
            Integer.parseInt(
                values.getProperty("server.port", values.getProperty("SERVER_PORT", "18081"))));
    if (!result.url().startsWith("jdbc:postgresql://127.0.0.1:5432/"))
      throw new IllegalArgumentException(
          "Este lanzador solo admite la conexion PostgreSQL local configurada expresamente.");
    return result;
  }

  private static String required(Properties values, String name) {
    var value = values.getProperty(name);
    if (value == null || value.isBlank())
      throw new IllegalArgumentException(
          "Falta una propiedad de conexion en backend/.env: " + name);
    return value;
  }

  public Connection open() throws SQLException {
    return DriverManager.getConnection(url, username, password);
  }

  @Override
  public String toString() {
    return "Conexion local (credenciales privadas)";
  }
}
