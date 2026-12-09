package com.spiedopos.support;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.spiedopos.SpiedoPosApplication;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import org.springframework.boot.SpringApplication;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Entorno local desechable: nunca se compila dentro del JAR de produccion. */
public final class LocalDemo {
  public static void main(String[] args) throws Exception {
    var pg = TestDatabase.start();
    boolean recovery = Boolean.getBoolean("spiedo.demo.recovery");
    var inbox =
        recovery
            ? new LocalSmtpInbox(Path.of("target", "recovery-mailbox-" + UUID.randomUUID()))
            : null;
    var app = new SpringApplication(SpiedoPosApplication.class, DemoServerConfig.class);
    org.springframework.context.ConfigurableApplicationContext context;
    try {
      var options =
          new ArrayList<>(
              List.of(
                  "--spring.datasource.url=" + pg.getJdbcUrl("postgres", "postgres"),
                  "--spring.datasource.username=postgres",
                  "--spring.datasource.password=postgres",
                  "--server.address=127.0.0.1",
                  "--server.port=" + System.getProperty("spiedo.demo.port", "18080"),
                  "--spiedo.security.allowed-origins=http://localhost:"
                      + System.getProperty("spiedo.demo.frontend-port", "5173")
                      + ",http://127.0.0.1:"
                      + System.getProperty("spiedo.demo.frontend-port", "5173"),
                  "--server.servlet.session.cookie.secure=false",
                  "--spiedo.recovery.mail-enabled=" + recovery,
                  "--spiedo.recovery.worker-enabled=" + recovery,
                  "--spiedo.demo=true"));
      if (inbox != null)
        options.addAll(
            List.of(
                "--spring.mail.host=127.0.0.1",
                "--spring.mail.port=" + inbox.port(),
                "--spring.mail.username=demo@example.test",
                "--spring.mail.password=" + UUID.randomUUID(),
                "--spring.mail.properties.mail.smtp.auth=false",
                "--spring.mail.properties.mail.smtp.starttls.enable=false",
                "--spring.mail.properties.mail.smtp.starttls.required=false",
                "--spiedo.recovery.from=demo@example.test",
                "--spiedo.recovery.suggested-email=duena@example.test",
                "--spiedo.recovery.secret="
                    + Base64.getEncoder()
                        .encodeToString(
                            java.security.SecureRandom.getInstanceStrong().generateSeed(32)),
                "--spiedo.recovery.poll-ms=200"));
      context = app.run(options.toArray(String[]::new));
    } catch (Exception ex) {
      pg.close();
      if (inbox != null) inbox.close();
      throw ex;
    }
    Runtime.getRuntime()
        .addShutdownHook(
            new Thread(
                () -> {
                  context.close();
                  if (inbox != null)
                    try {
                      inbox.close();
                    } catch (Exception ignored) {
                      /* cierre local */
                    }
                  try {
                    pg.close();
                  } catch (Exception ignored) {
                    /* cierre local */
                  }
                }));
    var jdbc = context.getBean(JdbcTemplate.class);
    var encoder = context.getBean(PasswordEncoder.class);
    long company =
        jdbc.queryForObject(
            "INSERT INTO empresa(razon_social,nombre_comercial,nit_ci,direccion_legal) VALUES('Demostracion local','Rosticería Betty','SOLO-PRUEBA','Direccion de prueba') RETURNING id",
            Long.class);
    long central =
        jdbc.queryForObject(
            "INSERT INTO sucursales(empresa_id,codigo,nombre,direccion,es_matriz) VALUES(?,'CENTRAL','Central','Direccion de prueba',true) RETURNING id",
            Long.class,
            company);
    long second =
        jdbc.queryForObject(
            "INSERT INTO sucursales(empresa_id,codigo,nombre,direccion) VALUES(?,'SEGUNDA','Segunda sucursal','Direccion de prueba') RETURNING id",
            Long.class,
            company);
    var accounts = new LinkedHashMap<String, Object>();
    long ownerId = 0;
    for (String role : List.of("CAJERO", "ADMIN")) {
      String key = role.equals("ADMIN") ? "duena" : "caja";
      String username = key + ".prueba",
          password = "Demo-" + UUID.randomUUID().toString().substring(0, 12);
      String name = role.equals("ADMIN") ? "Betty · Prueba" : "Cajero · Prueba";
      long id =
          jdbc.queryForObject(
              "INSERT INTO usuarios(nombre_completo,usuario,clave_hash) VALUES(?,?,?) RETURNING id",
              Long.class,
              name,
              username,
              encoder.encode(password));
      if (role.equals("ADMIN")) ownerId = id;
      jdbc.update(
          "INSERT INTO usuario_sucursales(usuario_id,sucursal_id,rol_id) SELECT ?,?,id FROM roles WHERE codigo=?",
          id,
          central,
          role);
      if (role.equals("ADMIN"))
        jdbc.update(
            "INSERT INTO usuario_sucursales(usuario_id,sucursal_id,rol_id) SELECT ?,?,id FROM roles WHERE codigo='ADMIN'",
            id,
            second);
      accounts.put(key, Map.of("username", username, "password", password));
    }
    // Catalogo ficticio sin stock, compras ni operaciones financieras.
    var scope =
        new com.spiedopos.identity.api.CurrentAccess.Scope(
            ownerId, central, Set.of("VER_CATALOGO", "GESTIONAR_CATALOGO", "GESTIONAR_PRECIOS"));
    var catalog = context.getBean(com.spiedopos.catalog.infrastructure.CatalogStore.class);
    var ingredients =
        context.getBean(com.spiedopos.inventory.infrastructure.reference.IngredientStore.class);
    long category =
        catalog
            .category(scope, new com.spiedopos.catalog.domain.CatalogData.CategoryInput("Pollos"))
            .id();
    long ingredientCategory =
        ingredients
            .category(
                scope,
                new com.spiedopos.inventory.domain.reference.IngredientData.CategoryInput(
                    "Alimentos y envases"))
            .id();
    long unit =
        jdbc.queryForObject("SELECT id FROM unidades_medida WHERE codigo='UNIDAD'", Long.class);
    long kg = jdbc.queryForObject("SELECT id FROM unidades_medida WHERE codigo='KG'", Long.class);
    long cooked =
        ingredients
            .create(
                scope,
                new com.spiedopos.inventory.domain.reference.IngredientData.Input(
                    "POLLO-COCIDO",
                    "Pollo cocido",
                    "Demostracion",
                    Long.toString(ingredientCategory),
                    Long.toString(unit),
                    "ELABORADO",
                    true,
                    null))
            .id();
    ingredients.create(
        scope,
        new com.spiedopos.inventory.domain.reference.IngredientData.Input(
            "POLLO-CRUDO",
            "Pollo crudo",
            "Existencia para venta directa",
            Long.toString(ingredientCategory),
            Long.toString(unit),
            "CRUDO",
            true,
            null));
    long potatoes =
        ingredients
            .create(
                scope,
                new com.spiedopos.inventory.domain.reference.IngredientData.Input(
                    "PAPAS",
                    "Papas",
                    "Demostracion",
                    Long.toString(ingredientCategory),
                    Long.toString(kg),
                    "CRUDO",
                    true,
                    null))
            .id();
    long box =
        ingredients
            .create(
                scope,
                new com.spiedopos.inventory.domain.reference.IngredientData.Input(
                    "CAJA",
                    "Caja para llevar",
                    "Demostracion",
                    Long.toString(ingredientCategory),
                    Long.toString(unit),
                    "ENVASE",
                    true,
                    null))
            .id();
    var names = List.of("1 pollo", "1/2 pollo", "1/4 pollo", "1/8 pollo");
    var portions = List.of("1", "0.5", "0.25", "0.125");
    var prices = List.of("90.00", "48.00", "25.00", "14.00");
    for (int n = 0; n < names.size(); n++) {
      var p =
          catalog.create(
              scope,
              new com.spiedopos.catalog.domain.CatalogData.CreateProduct(
                  new com.spiedopos.catalog.domain.CatalogData.ProductInput(
                      "POLLO-" + n,
                      names.get(n),
                      "Pollo al spiedo con guarnición",
                      Long.toString(category),
                      true,
                      null),
                  prices.get(n)));
      catalog.price(
          new com.spiedopos.identity.api.CurrentAccess.Scope(ownerId, second, scope.permissions()),
          p.id(),
          new com.spiedopos.catalog.domain.CatalogData.PriceInput(prices.get(n), true, null));
      var draft = catalog.draft(scope, p.id());
      var saved =
          catalog.save(
              scope,
              p.id(),
              draft.id(),
              new com.spiedopos.catalog.domain.CatalogData.RecipeInput(
                  "Ejemplo ficticio",
                  Long.toString(draft.revision()),
                  List.of(
                      new com.spiedopos.catalog.domain.CatalogData.LineInput(
                          Long.toString(cooked), portions.get(n), "0", "TODAS"),
                      new com.spiedopos.catalog.domain.CatalogData.LineInput(
                          Long.toString(potatoes), "0.18", "0", "TODAS"),
                      new com.spiedopos.catalog.domain.CatalogData.LineInput(
                          Long.toString(box), "1", "0", "PARA_LLEVAR"))));
      catalog.publish(
          scope,
          p.id(),
          saved.id(),
          new com.spiedopos.catalog.domain.CatalogData.PublishInput(
              Long.toString(saved.revision())));
    }
    var path = Path.of(System.getProperty("spiedo.demo.access-file", "target/demo-access.json"));
    Files.createDirectories(path.getParent());
    context
        .getBean(ObjectMapper.class)
        .writerWithDefaultPrettyPrinter()
        .writeValue(
            path.toFile(),
            Map.of(
                "mailbox",
                inbox == null ? "" : inbox.directory().toAbsolutePath().toString(),
                "accounts",
                accounts,
                "database",
                "PostgreSQL 16 temporal",
                "url",
                "http://127.0.0.1:" + System.getProperty("spiedo.demo.frontend-port", "5173")));
    System.out.println(
        "Demostracion aislada lista. Accesos temporales en " + path + "; no son usuarios reales.");
    new CountDownLatch(1).await();
  }

  // NIO2 evita el fallo AF_UNIX del selector NIO observado al arrancar Java
  // desde este entorno de escritorio Windows. Solo afecta la demostracion.
  @org.springframework.context.annotation.Configuration(proxyBeanMethods = false)
  public static class DemoServerConfig {
    @org.springframework.context.annotation.Bean
    org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory demoServer() {
      var factory =
          new org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory();
      factory.setProtocol("org.apache.coyote.http11.Http11Nio2Protocol");
      return factory;
    }
  }
}
