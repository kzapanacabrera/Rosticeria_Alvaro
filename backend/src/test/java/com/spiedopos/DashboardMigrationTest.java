package com.spiedopos;

import static org.assertj.core.api.Assertions.*;

import com.spiedopos.support.TestDatabase;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class DashboardMigrationTest {
  @Test
  void v107PreservesExistingExpenseAndDoesNotProduceCashOrStockEffects() throws Exception {
    try (var pg = TestDatabase.start()) {
      Flyway.configure()
          .dataSource(pg.getPostgresDatabase())
          .locations("classpath:db/v3")
          .target("106")
          .load()
          .migrate();
      var j = new JdbcTemplate(pg.getPostgresDatabase());
      long company =
          j.queryForObject(
              "INSERT INTO empresa(razon_social,nombre_comercial,nit_ci,direccion_legal) VALUES('Prueba','Prueba','MIGRACION107','Prueba') RETURNING id",
              Long.class);
      long branch =
          j.queryForObject(
              "INSERT INTO sucursales(empresa_id,codigo,nombre,direccion) VALUES(?,'M107','Prueba','Prueba') RETURNING id",
              Long.class,
              company);
      long user =
          j.queryForObject(
              "INSERT INTO usuarios(nombre_completo,usuario,clave_hash) VALUES('Prueba','migration107',crypt(gen_random_uuid()::text,gen_salt('bf'))) RETURNING id",
              Long.class);
      j.update(
          "INSERT INTO usuario_sucursales(usuario_id,sucursal_id,rol_id) SELECT ?,?,id FROM roles WHERE codigo='ADMIN'",
          user,
          branch);
      long id =
          j.queryForObject(
              "INSERT INTO gastos_operativos(sucursal_id,categoria_id,usuario_id,usuario_autorizo_id,fecha_devengo,concepto,monto,medio_desembolso) SELECT ?,id,?,?,'2026-10-01','Gasto anterior',12.34,'BANCO' FROM categorias_gasto WHERE codigo='SERVICIOS' RETURNING id",
              Long.class,
              branch,
              user,
              user);
      String before =
          j.queryForObject(
              "SELECT to_jsonb(g)::text FROM gastos_operativos g WHERE id=?", String.class, id);
      assertThat(
              Flyway.configure()
                  .dataSource(pg.getPostgresDatabase())
                  .locations("classpath:db/v3")
                  .target("107")
                  .load()
                  .migrate()
                  .migrationsExecuted)
          .isEqualTo(1);
      assertThat(
              j.queryForObject(
                  "SELECT (to_jsonb(g)-'clave_operacion')::text FROM gastos_operativos g WHERE id=?",
                  String.class,
                  id))
          .isEqualTo(before);
      assertThat(j.queryForObject("SELECT count(*) FROM movimientos_caja", Long.class)).isZero();
      assertThat(j.queryForObject("SELECT count(*) FROM movimientos_inventario", Long.class))
          .isZero();
    }
  }
}
