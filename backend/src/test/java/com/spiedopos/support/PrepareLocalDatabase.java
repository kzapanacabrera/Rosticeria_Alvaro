package com.spiedopos.support;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.*;
import java.sql.*;
import java.util.*;
import org.flywaydb.core.Flyway;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/** Adopcion explicita de una V3 manual, solo tras backup externo y comparacion completa. */
public final class PrepareLocalDatabase {
  public static void main(String[] args) throws Exception {
    var settings = LocalConnection.read();
    String expected = System.getProperty("spiedo.prepare.database");
    String backup = System.getProperty("spiedo.prepare.backup");
    if (expected == null
        || backup == null
        || !Files.isRegularFile(Path.of(backup))
        || Files.size(Path.of(backup)) == 0)
      throw new IllegalArgumentException(
          "Indica la base de pruebas y un respaldo existente antes de preparar el historial.");
    try (var target = settings.open()) {
      target.setReadOnly(true);
      String actual = scalar(target, "SELECT current_database()");
      if (!actual.equals(expected))
        throw new IllegalArgumentException(
            "La base configurada no coincide con la base de pruebas solicitada.");
      if (!scalar(target, "SELECT to_regclass('public.flyway_schema_history') IS NOT NULL")
          .equals("f"))
        throw new IllegalStateException(
            "La base ya tiene historial. Utiliza el arranque normal; esta adopcion no se repite.");
      var observed = snapshot(target);
      try (var reference = TestDatabase.start();
          var connection = reference.getPostgresDatabase().getConnection()) {
        Flyway.configure()
            .dataSource(reference.getPostgresDatabase())
            .locations("classpath:db/v3")
            .target("100")
            .load()
            .migrate();
        var approved = snapshot(connection);
        var differences = new TreeMap<String, Object>();
        for (String part : approved.keySet())
          if (!approved.get(part).equals(observed.get(part))) {
            var missing = new TreeSet<>(approved.get(part));
            missing.removeAll(observed.get(part));
            var extra = new TreeSet<>(observed.get(part));
            extra.removeAll(approved.get(part));
            differences.put(part, Map.of("missing", missing, "extra", extra));
          }
        Files.createDirectories(Path.of("local-data"));
        var mapper = new ObjectMapper();
        mapper
            .writerWithDefaultPrettyPrinter()
            .writeValue(
                Path.of("local-data/v3-comparison.json").toFile(),
                Map.of(
                    "database",
                    actual,
                    "serverVersion",
                    scalar(target, "SHOW server_version"),
                    "differences",
                    differences,
                    "counts",
                    approved.entrySet().stream()
                        .collect(
                            java.util.stream.Collectors.toMap(
                                Map.Entry::getKey, e -> e.getValue().size()))));
        if (!differences.isEmpty())
          throw new IllegalStateException(
              "La estructura no coincide con V3. Revisa local-data/v3-comparison.json; no se modifico la base de destino.");
      }
    }
    var flyway =
        Flyway.configure()
            .dataSource(settings.url(), settings.username(), settings.password())
            .locations("classpath:db/v3")
            .baselineOnMigrate(false)
            .cleanDisabled(true)
            .baselineVersion("100")
            .baselineDescription("V3 manual verificada y respaldada")
            .load();
    flyway.baseline();
    var result = flyway.migrate();
    System.out.println(
        "V3 verificada. Baseline 100 registrado; migraciones nuevas: " + result.migrationsExecuted);
    seedTestAccess(settings);
  }

  private static String scalar(Connection connection, String sql) throws SQLException {
    try (var s = connection.createStatement();
        var rs = s.executeQuery(sql)) {
      rs.next();
      return rs.getString(1);
    }
  }

  public static Map<String, SortedSet<String>> snapshot(Connection connection) throws SQLException {
    var queries = new LinkedHashMap<String, String>();
    queries.put(
        "tables",
        "SELECT tablename FROM pg_tables WHERE schemaname='public' AND tablename<>'flyway_schema_history'");
    queries.put(
        "columns",
        """
      SELECT json_build_array(c.relname,a.attnum,a.attname,format_type(a.atttypid,a.atttypmod),a.attnotnull,a.attidentity,a.attgenerated,pg_get_expr(d.adbin,d.adrelid))::text
      FROM pg_attribute a JOIN pg_class c ON c.oid=a.attrelid JOIN pg_namespace n ON n.oid=c.relnamespace
      LEFT JOIN pg_attrdef d ON d.adrelid=c.oid AND d.adnum=a.attnum
      WHERE n.nspname='public' AND c.relkind IN ('r','v') AND a.attnum>0 AND NOT a.attisdropped AND c.relname<>'flyway_schema_history'
      """);
    queries.put(
        "constraints",
        """
      SELECT json_build_array(c.relname,k.conname,k.contype,pg_get_constraintdef(k.oid),k.condeferrable,k.condeferred,k.convalidated)::text
      FROM pg_constraint k JOIN pg_class c ON c.oid=k.conrelid JOIN pg_namespace n ON n.oid=c.relnamespace
      WHERE n.nspname='public' AND c.relname<>'flyway_schema_history' AND k.contype<>'n'
      """);
    queries.put(
        "indexes",
        "SELECT json_build_array(tablename,indexname,indexdef)::text FROM pg_indexes WHERE schemaname='public' AND tablename<>'flyway_schema_history'");
    queries.put(
        "triggers",
        "SELECT json_build_array(c.relname,t.tgname,t.tgenabled,pg_get_triggerdef(t.oid))::text FROM pg_trigger t JOIN pg_class c ON c.oid=t.tgrelid JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='public' AND NOT t.tgisinternal AND c.relname<>'flyway_schema_history'");
    queries.put(
        "functions",
        """
      SELECT json_build_array(p.proname,pg_get_function_identity_arguments(p.oid),pg_get_function_result(p.oid),l.lanname,p.provolatile,p.prosecdef,p.proconfig,p.prosrc)::text
      FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace JOIN pg_language l ON l.oid=p.prolang
      WHERE n.nspname='public' AND NOT EXISTS(SELECT 1 FROM pg_depend d WHERE d.objid=p.oid AND d.classid='pg_proc'::regclass AND d.deptype='e')
      """);
    queries.put(
        "views",
        "SELECT json_build_array(viewname,definition)::text FROM pg_views WHERE schemaname='public'");
    queries.put(
        "sequences",
        "SELECT json_build_array(sequencename,data_type,start_value,min_value,max_value,increment_by,cycle,cache_size)::text FROM pg_sequences WHERE schemaname='public' AND sequencename NOT LIKE 'flyway%'");
    queries.put("roles", "SELECT json_build_array(codigo,nombre,descripcion)::text FROM roles");
    queries.put(
        "permissions", "SELECT json_build_array(codigo,modulo,descripcion)::text FROM permisos");
    queries.put(
        "rolePermissions",
        "SELECT json_build_array(r.codigo,p.codigo)::text FROM rol_permisos rp JOIN roles r ON r.id=rp.rol_id JOIN permisos p ON p.id=rp.permiso_id");
    queries.put(
        "units",
        "SELECT json_build_array(codigo,nombre,simbolo,permite_decimales)::text FROM unidades_medida");
    var snapshot = new LinkedHashMap<String, SortedSet<String>>();
    for (var query : queries.entrySet()) {
      var values = new TreeSet<String>();
      try (var statement = connection.createStatement();
          var rows = statement.executeQuery(query.getValue())) {
        while (rows.next())
          values.add(rows.getString(1).replace("\\r\\n", "\\n").replace("\r\n", "\n"));
      }
      snapshot.put(query.getKey(), values);
    }
    return snapshot;
  }

  private static void seedTestAccess(LocalConnection settings) throws Exception {
    try (var connection = settings.open()) {
      // No mezclar fixtures con una base que ya fue configurada por el usuario.
      if (!scalar(
              connection,
              "SELECT (SELECT count(*) FROM empresa)+(SELECT count(*) FROM sucursales)+(SELECT count(*) FROM usuarios)")
          .equals("0")) {
        System.out.println(
            "Se conservaron los datos de acceso existentes; no se insertaron usuarios ficticios.");
        return;
      }
      connection.setAutoCommit(false);
      var accounts = new LinkedHashMap<String, Object>();
      try {
        long company =
            insert(
                connection,
                "INSERT INTO empresa(razon_social,nombre_comercial,nit_ci,direccion_legal) VALUES(?,?,?,?) RETURNING id",
                "Empresa de pruebas",
                "Rosticería · Pruebas",
                "SOLO-PRUEBAS-" + UUID.randomUUID().toString().substring(0, 8),
                "Dirección ficticia de pruebas");
        long branch =
            insert(
                connection,
                "INSERT INTO sucursales(empresa_id,codigo,nombre,direccion,es_matriz) VALUES(?,'CENTRAL','Central de pruebas','Dirección ficticia de pruebas',true) RETURNING id",
                company);
        var encoder = new BCryptPasswordEncoder(12);
        for (String role : List.of("ADMIN", "CAJERO")) {
          String label = role.equals("ADMIN") ? "duena" : "caja";
          String username = label + ".prueba", password = "Prueba-" + UUID.randomUUID();
          long user =
              insert(
                  connection,
                  "INSERT INTO usuarios(nombre_completo,usuario,clave_hash) VALUES(?,?,?) RETURNING id",
                  label + " · Pruebas",
                  username,
                  encoder.encode(password));
          try (var statement =
              connection.prepareStatement(
                  "INSERT INTO usuario_sucursales(usuario_id,sucursal_id,rol_id) SELECT ?,?,id FROM roles WHERE codigo=?")) {
            statement.setLong(1, user);
            statement.setLong(2, branch);
            statement.setString(3, role);
            statement.executeUpdate();
          }
          accounts.put(label, Map.of("username", username, "password", password));
        }
        var file = Path.of("local-data/access.json");
        if (Files.exists(file))
          throw new IllegalStateException(
              "Ya existe un archivo de accesos; se conserva sin reemplazar.");
        new ObjectMapper()
            .writerWithDefaultPrettyPrinter()
            .writeValue(
                file.toFile(),
                Map.of(
                    "database",
                    scalar(connection, "SELECT current_database()"),
                    "accounts",
                    accounts,
                    "temporaryDatabase",
                    false,
                    "testData",
                    true));
        connection.commit();
        System.out.println(
            "Accesos ficticios preparados. Consultar backend/local-data/access.json; las claves no se imprimen.");
      } catch (Exception ex) {
        connection.rollback();
        throw ex;
      }
    }
  }

  private static long insert(Connection connection, String sql, Object... params)
      throws SQLException {
    try (var statement = connection.prepareStatement(sql)) {
      for (int n = 0; n < params.length; n++) statement.setObject(n + 1, params[n]);
      try (var rs = statement.executeQuery()) {
        rs.next();
        return rs.getLong(1);
      }
    }
  }
}
