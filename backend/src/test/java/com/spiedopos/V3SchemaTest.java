package com.spiedopos;

import static org.assertj.core.api.Assertions.*;

import com.spiedopos.support.TestDatabase;
import java.nio.file.*;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

class V3SchemaTest {
  @Test
  void costEvolutionPreservesAmountsAndMarksPreviouslyUnpricedMixedStockAndProductionPending()
      throws Exception {
    try (var pg = TestDatabase.start()) {
      var source = pg.getPostgresDatabase();
      Flyway.configure()
          .dataSource(source)
          .locations("classpath:db/v3")
          .target("111")
          .load()
          .migrate();
      var j = new org.springframework.jdbc.core.JdbcTemplate(source);
      long company =
          j.queryForObject(
              "INSERT INTO empresa(razon_social,nombre_comercial,nit_ci,direccion_legal) VALUES('Evolucion','Evolucion','COSTO','Local') RETURNING id",
              Long.class);
      long branch =
          j.queryForObject(
              "INSERT INTO sucursales(empresa_id,codigo,nombre,direccion) VALUES(?,'COSTO','Local','Local') RETURNING id",
              Long.class,
              company);
      long user =
          j.queryForObject(
              "INSERT INTO usuarios(nombre_completo,usuario,clave_hash) VALUES('Evolucion','costos',crypt(gen_random_uuid()::text,gen_salt('bf'))) RETURNING id",
              Long.class);
      j.update(
          "INSERT INTO usuario_sucursales(usuario_id,sucursal_id,rol_id) SELECT ?,?,id FROM roles WHERE codigo='ADMIN'",
          user,
          branch);
      long category =
          j.queryForObject(
              "INSERT INTO categorias_insumo(nombre) VALUES('Evolucion costos') RETURNING id",
              Long.class);
      long raw =
          j.queryForObject(
              "INSERT INTO insumos(categoria_id,unidad_medida_id,codigo,nombre,naturaleza) SELECT ?,id,'CRUDO-COSTO','Crudo','CRUDO' FROM unidades_medida WHERE codigo='UNIDAD' RETURNING id",
              Long.class,
              category);
      long cooked =
          j.queryForObject(
              "INSERT INTO insumos(categoria_id,unidad_medida_id,codigo,nombre,naturaleza,controla_tandas) SELECT ?,id,'COCIDO-COSTO','Cocido','ELABORADO',true FROM unidades_medida WHERE codigo='UNIDAD' RETURNING id",
              Long.class,
              category);
      j.update(
          "INSERT INTO movimientos_inventario(sucursal_id,insumo_id,usuario_id,tipo_movimiento,cantidad,costo_unitario_aplicado,motivo,clave_idempotencia) VALUES(?,?,?,'APERTURA',10,0,'Costo desconocido',gen_random_uuid()),(?,?,?,'AJUSTE_POSITIVO',10,10,'Conteo',gen_random_uuid())",
          branch,
          raw,
          user,
          branch,
          raw,
          user);
      long batch =
          j.queryForObject(
              "INSERT INTO tandas_spiedo(sucursal_id,usuario_spiedero_id,insumo_pollo_crudo_id,insumo_pollo_cocido_id,numero_tanda,horno_identificador,espadas_cargadas,pollos_por_espada,total_pollos_crudos_cargados) VALUES(?,?,?,?,'EVOLUCION','Horno',1,4,4) RETURNING id",
              Long.class,
              branch,
              user,
              raw,
              cooked);
      j.update(
          "INSERT INTO tanda_consumos(tanda_id,sucursal_id,insumo_id,cantidad) VALUES(?,?,?,4)",
          batch,
          branch,
          raw);
      j.update("UPDATE tandas_spiedo SET estado='EN_FUEGO' WHERE id=?", batch);
      j.update(
          "UPDATE tandas_spiedo SET estado='LISTO_DESPACHO',pollos_listos_para_venta=4 WHERE id=?",
          batch);
      long productCategory =
          j.queryForObject(
              "INSERT INTO categorias_producto(codigo,nombre) VALUES('COSTO-HIST','Historico costos') RETURNING id",
              Long.class);
      long product =
          j.queryForObject(
              "INSERT INTO productos(categoria_id,codigo,nombre) VALUES(?,'COSTO-HIST','Plato historico') RETURNING id",
              Long.class,
              productCategory);
      j.update(
          "INSERT INTO productos_sucursal(sucursal_id,producto_id,precio_venta) VALUES(?,?,10)",
          branch,
          product);
      long recipe =
          j.queryForObject(
              "INSERT INTO recetas(producto_id,version) VALUES(?,1) RETURNING id",
              Long.class,
              product);
      j.update(
          "INSERT INTO recetas_escandallo(receta_id,insumo_id,cantidad_neta,aplica_modalidad) VALUES(?,?,1,'TODAS')",
          recipe,
          cooked);
      j.update("UPDATE recetas SET estado='PUBLICADA' WHERE id=?", recipe);
      long order =
          j.queryForObject(
              "INSERT INTO ordenes(sucursal_id,canal_venta_id,usuario_cajero_id,numero_comanda,modalidad) SELECT ?,id,?,'COSTO-HIST','SALON' FROM canales_venta ORDER BY id LIMIT 1 RETURNING id",
              Long.class,
              branch,
              user);
      long detail =
          j.queryForObject(
              "INSERT INTO orden_detalles(orden_id,sucursal_id,producto_id,receta_id,producto_nombre_aplicado,cantidad,precio_unitario) VALUES(?,?,?,?,'Plato historico',1,10) RETURNING id",
              Long.class,
              order,
              branch,
              product,
              recipe);
      j.queryForObject("SELECT fn_consumir_detalle(?,?)", Object.class, detail, user);
      j.update(
          "INSERT INTO registro_mermas(sucursal_id,usuario_id,insumo_id,tipo_merma_id,cantidad,costo_unitario,tratamiento_stock,observacion_motivo) SELECT ?,?,?,id,1,0,'DESCONTAR','Perdida anterior' FROM tipos_merma WHERE codigo<>'CANCELACION' ORDER BY id LIMIT 1",
          branch,
          user,
          raw);
      String oldConsumptions =
          j.queryForObject(
              "SELECT jsonb_agg(to_jsonb(t) ORDER BY id)::text FROM orden_consumos t",
              String.class);
      String oldLosses =
          j.queryForObject(
              "SELECT jsonb_agg(to_jsonb(t) ORDER BY id)::text FROM registro_mermas t",
              String.class);
      String before =
          j.queryForObject(
              "SELECT jsonb_agg(to_jsonb(m) ORDER BY id)::text FROM movimientos_inventario m",
              String.class);
      String oldBatches =
          j.queryForObject(
              "SELECT jsonb_agg(to_jsonb(t) ORDER BY id)::text FROM tandas_spiedo t", String.class);
      var flyway = Flyway.configure().dataSource(source).locations("classpath:db/v3").load();
      // La migracion de retiro cambia metadatos, no cantidades ni documentos de produccion.

      assertThat(flyway.migrate().migrationsExecuted).isEqualTo(11);
      flyway.validate();
      assertThat(
              j.queryForObject(
                  "SELECT jsonb_agg(to_jsonb(t) ORDER BY id)::text FROM tandas_spiedo t",
                  String.class))
          .isEqualTo(oldBatches);
      assertThat(j.queryForObject("SELECT count(*) FROM insumos WHERE controla_tandas", Long.class))
          .isZero();
      assertThatThrownBy(
              () ->
                  j.update(
                      "UPDATE tandas_spiedo SET horno_identificador='Cambiar' WHERE id=?", batch))
          .isInstanceOf(org.springframework.dao.DataAccessException.class);
      assertThatThrownBy(
              () -> j.update("UPDATE insumos SET controla_tandas=true WHERE id=?", cooked))
          .isInstanceOf(org.springframework.dao.DataAccessException.class);

      assertThat(
              j.queryForObject(
                  "SELECT jsonb_agg(to_jsonb(t)-'costo_confirmado' ORDER BY id)::text FROM orden_consumos t",
                  String.class))
          .isEqualTo(oldConsumptions);
      assertThat(
              j.queryForObject(
                  "SELECT jsonb_agg(to_jsonb(t)-'costo_confirmado' ORDER BY id)::text FROM registro_mermas t",
                  String.class))
          .isEqualTo(oldLosses);
      assertThatThrownBy(() -> j.update("UPDATE orden_consumos SET cantidad=cantidad+1"))
          .isInstanceOf(org.springframework.dao.DataAccessException.class);
      assertThatThrownBy(() -> j.update("UPDATE registro_mermas SET costo_confirmado=true"))
          .isInstanceOf(org.springframework.dao.DataAccessException.class);
      assertThat(
              j.queryForObject(
                  "SELECT jsonb_agg(to_jsonb(m)-ARRAY['costo_confirmado','correccion_compra_id'] ORDER BY id)::text FROM movimientos_inventario m",
                  String.class))
          .isEqualTo(before);
      assertThat(
              j.queryForList(
                  "SELECT costo_confirmado FROM inventario_sucursal WHERE sucursal_id=?",
                  Boolean.class,
                  branch))
          .containsOnly(false);
      assertThat(
              j.queryForObject(
                  "SELECT costo_unitario_promedio FROM inventario_sucursal WHERE sucursal_id=? AND insumo_id=?",
                  java.math.BigDecimal.class,
                  branch,
                  cooked))
          .isEqualByComparingTo("5");
      assertThatThrownBy(
              () ->
                  j.update(
                      "UPDATE movimientos_inventario SET costo_confirmado=true WHERE sucursal_id=?",
                      branch))
          .isInstanceOf(org.springframework.dao.DataAccessException.class);
      // A previously cooked balance remains sellable without touching its frozen batch.
      long nextDetail =
          j.queryForObject(
              "INSERT INTO orden_detalles(orden_id,sucursal_id,producto_id,receta_id,producto_nombre_aplicado,cantidad,precio_unitario) VALUES(?,?,?,?,'Plato posterior',1,10) RETURNING id",
              Long.class,
              order,
              branch,
              product,
              recipe);
      j.queryForObject("SELECT fn_consumir_detalle(?,?)", Object.class, nextDetail, user);
      assertThat(
              j.queryForObject(
                  "SELECT stock_actual FROM inventario_sucursal WHERE sucursal_id=? AND insumo_id=?",
                  java.math.BigDecimal.class,
                  branch,
                  cooked))
          .isEqualByComparingTo("2");
      assertThat(j.queryForObject("SELECT count(*) FROM tanda_despachos", Long.class)).isEqualTo(1);
      assertThat(
              j.queryForObject(
                  "SELECT jsonb_agg(to_jsonb(t) ORDER BY id)::text FROM tandas_spiedo t",
                  String.class))
          .isEqualTo(oldBatches);
    }
  }

  @Test
  void purchasingEvolutionPreservesReceivedDocumentsAndDoesNotReceiveTheirStockAgain()
      throws Exception {
    try (var pg = TestDatabase.start()) {
      Flyway.configure()
          .dataSource(pg.getPostgresDatabase())
          .locations("classpath:db/v3")
          .target("105")
          .load()
          .migrate();
      var jdbc = new org.springframework.jdbc.core.JdbcTemplate(pg.getPostgresDatabase());
      long company =
          jdbc.queryForObject(
              "INSERT INTO empresa(razon_social,nombre_comercial,nit_ci,direccion_legal) VALUES('Prueba','Prueba','EVOLUCION','Prueba') RETURNING id",
              Long.class);
      long branch =
          jdbc.queryForObject(
              "INSERT INTO sucursales(empresa_id,codigo,nombre,direccion) VALUES(?,'EVO','Prueba','Prueba') RETURNING id",
              Long.class,
              company);
      long user =
          jdbc.queryForObject(
              "INSERT INTO usuarios(nombre_completo,usuario,clave_hash) VALUES('Prueba','evolucion',crypt(gen_random_uuid()::text,gen_salt('bf'))) RETURNING id",
              Long.class);
      jdbc.update(
          "INSERT INTO usuario_sucursales(usuario_id,sucursal_id,rol_id) SELECT ?,?,id FROM roles WHERE codigo='ADMIN'",
          user,
          branch);
      long supplier =
          jdbc.queryForObject(
              "INSERT INTO proveedores(razon_social,nit_ci) VALUES('Proveedor anterior','EVO') RETURNING id",
              Long.class);
      long category =
          jdbc.queryForObject(
              "INSERT INTO categorias_insumo(nombre) VALUES('Evolucion') RETURNING id", Long.class);
      long ingredient =
          jdbc.queryForObject(
              "INSERT INTO insumos(categoria_id,unidad_medida_id,codigo,nombre,naturaleza) SELECT ?,id,'EVO','Insumo previo','CRUDO' FROM unidades_medida WHERE codigo='KG' RETURNING id",
              Long.class,
              category);
      long pack =
          jdbc.queryForObject(
              "INSERT INTO insumo_presentaciones(insumo_id,nombre,unidad_compra_id,factor_a_unidad_base) SELECT ?,'Saco anterior',unidad_medida_id,3 FROM insumos WHERE id=? RETURNING id",
              Long.class,
              ingredient,
              ingredient);
      long purchase =
          jdbc.queryForObject(
              "INSERT INTO compras(sucursal_id,proveedor_id,usuario_id,documento_proveedor,fecha_documento) VALUES(?,?,?,'EVOLUCION',(now() AT TIME ZONE 'America/La_Paz')::date) RETURNING id",
              Long.class,
              branch,
              supplier,
              user);
      jdbc.update(
          "INSERT INTO compra_detalles(compra_id,sucursal_id,insumo_id,presentacion_id,presentacion_nombre,cantidad_compra,factor_a_unidad_base,precio_unitario_compra) VALUES(?,?,?,?,'Saco anterior',2,3,6)",
          purchase,
          branch,
          ingredient,
          pack);
      jdbc.update("UPDATE compras SET estado='RECIBIDA' WHERE id=?", purchase);
      assertThat(
              Flyway.configure()
                  .dataSource(pg.getPostgresDatabase())
                  .locations("classpath:db/v3")
                  .target("106")
                  .load()
                  .migrate()
                  .migrationsExecuted)
          .isEqualTo(1);
      assertThat(
              jdbc.queryForObject(
                  "SELECT proveedor_nombre_aplicado FROM compras WHERE id=?",
                  String.class,
                  purchase))
          .isEqualTo("Proveedor anterior");
      assertThat(
              jdbc.queryForObject(
                  "SELECT stock_actual FROM inventario_sucursal WHERE sucursal_id=? AND insumo_id=?",
                  java.math.BigDecimal.class,
                  branch,
                  ingredient))
          .isEqualByComparingTo("6");
      assertThat(
              jdbc.queryForObject(
                  "SELECT costo_unitario_promedio FROM inventario_sucursal WHERE sucursal_id=? AND insumo_id=?",
                  java.math.BigDecimal.class,
                  branch,
                  ingredient))
          .isEqualByComparingTo("2");
      assertThat(
              jdbc.queryForObject(
                  "SELECT count(*) FROM movimientos_inventario WHERE sucursal_id=?",
                  Long.class,
                  branch))
          .isEqualTo(1);
      assertThatThrownBy(
              () ->
                  jdbc.update(
                      "UPDATE compras SET observaciones='Cambiar documento' WHERE id=?", purchase))
          .hasMessageContaining("Compra recibida inmutable");
      assertThatThrownBy(
              () ->
                  jdbc.update(
                      "UPDATE compras SET proveedor_nombre_aplicado='Cambiar historia' WHERE id=?",
                      purchase))
          .hasMessageContaining("Compra recibida inmutable");
    }
  }

  @Test
  void manualAdoptionComparisonDetectsSchemaAndFunctionDrift() throws Exception {
    try (var pg = TestDatabase.start();
        var connection = pg.getPostgresDatabase().getConnection();
        var sql = connection.createStatement()) {
      Flyway.configure()
          .dataSource(pg.getPostgresDatabase())
          .locations("classpath:db/v3")
          .target("100")
          .load()
          .migrate();
      var approved = com.spiedopos.support.PrepareLocalDatabase.snapshot(connection);
      sql.execute("ALTER TABLE productos ADD COLUMN campo_inesperado text");
      sql.execute(
          "CREATE OR REPLACE FUNCTION fn_actualizar_fecha() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RETURN NEW; END $$");
      var changed = com.spiedopos.support.PrepareLocalDatabase.snapshot(connection);
      assertThat(changed.get("columns")).isNotEqualTo(approved.get("columns"));
      assertThat(changed.get("functions")).isNotEqualTo(approved.get("functions"));
      assertThat(changed.get("tables")).isEqualTo(approved.get("tables"));
    }
  }

  @Test
  void refusesToAdoptAnUnknownNonemptySchema() throws Exception {
    try (var pg = TestDatabase.start();
        var connection = pg.getPostgresDatabase().getConnection();
        var sql = connection.createStatement()) {
      sql.execute(
          "CREATE TABLE conservar_datos(id int PRIMARY KEY); INSERT INTO conservar_datos VALUES(1)");
      var flyway =
          Flyway.configure()
              .dataSource(pg.getPostgresDatabase())
              .locations("classpath:db/v3")
              .baselineOnMigrate(false)
              .load();
      assertThatThrownBy(flyway::migrate).hasMessageContaining("non-empty schema");
      var result = sql.executeQuery("SELECT count(*) FROM conservar_datos");
      result.next();
      assertThat(result.getInt(1)).isEqualTo(1);
    }
  }

  @Test
  void postgres16InstallsV3AndPreservesBusinessInvariants() throws Exception {
    try (var pg = TestDatabase.start();
        var connection = pg.getPostgresDatabase().getConnection()) {
      var flyway =
          Flyway.configure()
              .dataSource(pg.getPostgresDatabase())
              .locations("classpath:db/v3")
              .target("116")
              .load();
      assertThat(flyway.migrate().migrationsExecuted).isEqualTo(17);
      assertThat(flyway.migrate().migrationsExecuted).isZero();
      try (var sql = connection.createStatement()) {
        var result = sql.executeQuery("SHOW server_version");
        result.next();
        assertThat(result.getString(1)).startsWith("16.");
        result =
            sql.executeQuery(
                "SELECT count(*) FROM pg_tables WHERE schemaname='public' AND tablename<>'flyway_schema_history'");
        result.next();
        assertThat(result.getInt(1)).isEqualTo(73);
        sql.execute(Files.readString(Path.of("../docs/database/PRUEBAS_MODELO_V3.sql")));
      }
    }
  }

  @Test
  void catalogEvolutionPreservesAnInstalledV100() throws Exception {
    try (var pg = TestDatabase.start();
        var connection = pg.getPostgresDatabase().getConnection();
        var sql = connection.createStatement()) {
      Flyway.configure()
          .dataSource(pg.getPostgresDatabase())
          .locations("classpath:db/v3")
          .target("100")
          .load()
          .migrate();
      sql.execute(
          "INSERT INTO categorias_producto(codigo,nombre) VALUES('CONSERVAR','Conservar'); INSERT INTO productos(categoria_id,codigo,nombre,imagen_url) SELECT id,'CONSERVAR','Producto existente','foto-anterior.jpg' FROM categorias_producto WHERE codigo='CONSERVAR'");
      var migration =
          Flyway.configure()
              .dataSource(pg.getPostgresDatabase())
              .locations("classpath:db/v3")
              .load()
              .migrate();
      assertThat(migration.migrationsExecuted).isEqualTo(22);
      var rows =
          sql.executeQuery("SELECT nombre,imagen_url FROM productos WHERE codigo='CONSERVAR'");
      rows.next();
      assertThat(rows.getString(1)).isEqualTo("Producto existente");
      assertThat(rows.getString(2)).isEqualTo("foto-anterior.jpg");
    }
  }

  @Test
  void baselineIsTheApprovedSnapshotWithoutTheStandaloneInstallerWrapper() throws Exception {
    String source =
        Files.readString(Path.of("../spiedopos_postgresql16_ddl.txt")).replace("\r\n", "\n");
    String expected =
        source
            .substring(
                source.indexOf("CREATE EXTENSION IF NOT EXISTS pgcrypto;"),
                source.lastIndexOf("COMMIT;"))
            .strip();
    String baseline =
        Files.readString(Path.of("src/main/resources/db/v3/V100__v3_baseline.sql"))
            .replace("\r\n", "\n");
    assertThat(baseline.substring(baseline.indexOf("CREATE EXTENSION")).strip())
        .isEqualTo(expected);
  }

  @Test
  void declaredPurchaseTotalsEvolveWithoutRewritingReceivedDocumentsOrRepeatingStock()
      throws Exception {
    try (var pg = TestDatabase.start()) {
      var source = pg.getPostgresDatabase();
      Flyway.configure()
          .dataSource(source)
          .locations("classpath:db/v3")
          .target("118")
          .load()
          .migrate();
      var j = new org.springframework.jdbc.core.JdbcTemplate(source);
      long company =
          j.queryForObject(
              "INSERT INTO empresa(razon_social,nombre_comercial,nit_ci,direccion_legal) VALUES('Evolucion','Evolucion','TOTAL','Local') RETURNING id",
              Long.class);
      long branch =
          j.queryForObject(
              "INSERT INTO sucursales(empresa_id,codigo,nombre,direccion) VALUES(?,'TOTAL','Local','Local') RETURNING id",
              Long.class,
              company);
      long user =
          j.queryForObject(
              "INSERT INTO usuarios(nombre_completo,usuario,clave_hash) VALUES('Evolucion','importe-total',crypt(gen_random_uuid()::text,gen_salt('bf'))) RETURNING id",
              Long.class);
      j.update(
          "INSERT INTO usuario_sucursales(usuario_id,sucursal_id,rol_id) SELECT ?,?,id FROM roles WHERE codigo='ADMIN'",
          user,
          branch);
      long category =
          j.queryForObject(
              "INSERT INTO categorias_insumo(nombre) VALUES('Importes') RETURNING id", Long.class);
      long ingredient =
          j.queryForObject(
              "INSERT INTO insumos(categoria_id,unidad_medida_id,codigo,nombre,naturaleza) SELECT ?,id,'IMPORTE','Arroz','CRUDO' FROM unidades_medida WHERE codigo='KG' RETURNING id",
              Long.class,
              category);
      long pack =
          j.queryForObject(
              "SELECT id FROM insumo_presentaciones WHERE insumo_id=?", Long.class, ingredient);
      long purchase =
          j.queryForObject(
              "INSERT INTO compras(sucursal_id,usuario_id,documento_proveedor,fecha_documento) VALUES(?,?,'ANTERIOR',CURRENT_DATE) RETURNING id",
              Long.class,
              branch,
              user);
      j.update(
          "INSERT INTO compra_detalles(compra_id,sucursal_id,insumo_id,presentacion_id,presentacion_nombre,cantidad_compra,factor_a_unidad_base,precio_unitario_compra) VALUES(?,?,?,?,'Base',3,1,0.333333)",
          purchase,
          branch,
          ingredient,
          pack);
      j.update("UPDATE compras SET estado='RECIBIDA' WHERE id=?", purchase);
      var snapshots = new java.util.LinkedHashMap<String, String>();
      for (String table :
          java.util.List.of(
              "compras", "compra_detalles", "movimientos_inventario", "inventario_sucursal")) {
        snapshots.put(
            table,
            j.queryForObject(
                "SELECT jsonb_agg(to_jsonb(t) ORDER BY to_jsonb(t)::text)::text FROM "
                    + table
                    + " t",
                String.class));
      }
      var flyway =
          Flyway.configure().dataSource(source).locations("classpath:db/v3").target("119").load();
      assertThat(flyway.migrate().migrationsExecuted).isEqualTo(1);
      assertThat(flyway.migrate().migrationsExecuted).isZero();
      flyway.validate();
      for (var entry : snapshots.entrySet()) {
        String projection =
            entry.getKey().equals("compra_detalles")
                ? "to_jsonb(t)-'importe_total_declarado'"
                : "to_jsonb(t)";
        assertThat(
                j.queryForObject(
                    "SELECT jsonb_agg("
                        + projection
                        + " ORDER BY to_jsonb(t)::text)::text FROM "
                        + entry.getKey()
                        + " t",
                    String.class))
            .isEqualTo(entry.getValue());
      }
      assertThat(
              j.queryForObject(
                  "SELECT total_linea FROM compra_detalles WHERE compra_id=?",
                  java.math.BigDecimal.class,
                  purchase))
          .isEqualByComparingTo("1");
      assertThatThrownBy(
              () ->
                  j.update(
                      "UPDATE compra_detalles SET importe_total_declarado=2 WHERE compra_id=?",
                      purchase))
          .hasMessageContaining("inmutable");
      long next =
          j.queryForObject(
              "INSERT INTO compras(sucursal_id,usuario_id,documento_proveedor,fecha_documento) VALUES(?,?,'NUEVA',CURRENT_DATE) RETURNING id",
              Long.class,
              branch,
              user);
      j.update(
          "INSERT INTO compra_detalles(compra_id,sucursal_id,insumo_id,presentacion_id,presentacion_nombre,cantidad_compra,factor_a_unidad_base,precio_unitario_compra,importe_total_declarado,total_linea) VALUES(?,?,?,?,'Base',20000,1,9,100.01,999)",
          next,
          branch,
          ingredient,
          pack);
      assertThat(
              j.queryForObject(
                  "SELECT total_linea FROM compra_detalles WHERE compra_id=?",
                  java.math.BigDecimal.class,
                  next))
          .isEqualByComparingTo("100.01");
      assertThat(
              j.queryForObject(
                  "SELECT precio_unitario_compra FROM compra_detalles WHERE compra_id=?",
                  java.math.BigDecimal.class,
                  next))
          .isEqualByComparingTo("0.005001");
    }
  }
}
