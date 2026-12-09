package com.spiedopos;

import static org.assertj.core.api.Assertions.*;

import com.spiedopos.support.TestDatabase;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class KitchenRetirementMigrationTest {
  @Test
  void retiresOnlyKitchenAccessPreservingOtherJobsCredentialsAndBusinessHistory() throws Exception {
    try (var pg = TestDatabase.start()) {
      var source = pg.getPostgresDatabase();
      Flyway.configure()
          .dataSource(source)
          .locations("classpath:db/v3")
          .target("114")
          .load()
          .migrate();
      var j = new JdbcTemplate(source);
      long company =
          j.queryForObject(
              "INSERT INTO empresa(razon_social,nombre_comercial,nit_ci,direccion_legal) VALUES('Retiro','Retiro','RETIRO','Local') RETURNING id",
              Long.class);
      long first =
          j.queryForObject(
              "INSERT INTO sucursales(empresa_id,codigo,nombre,direccion) VALUES(?,'A','Central','Local') RETURNING id",
              Long.class,
              company);
      long second =
          j.queryForObject(
              "INSERT INTO sucursales(empresa_id,codigo,nombre,direccion) VALUES(?,'B','Segunda','Local') RETURNING id",
              Long.class,
              company);
      for (String username : List.of("owner", "kitchen", "mixed", "cashier")) {
        j.update(
            "INSERT INTO usuarios(nombre_completo,usuario,clave_hash) VALUES(?,?,crypt(gen_random_uuid()::text,gen_salt('bf')))",
            username,
            username);
      }
      for (String username : List.of("owner", "kitchen", "mixed", "cashier")) {
        String code =
            username.equals("owner") ? "ADMIN" : username.equals("cashier") ? "CAJERO" : "COCINA";
        j.update(
            "INSERT INTO usuario_sucursales(usuario_id,sucursal_id,rol_id) SELECT u.id,?,r.id FROM usuarios u CROSS JOIN roles r WHERE u.usuario=? AND r.codigo=?",
            first,
            username,
            code);
      }
      j.update(
          "INSERT INTO usuario_sucursales(usuario_id,sucursal_id,rol_id) SELECT u.id,?,r.id FROM usuarios u CROSS JOIN roles r WHERE u.usuario='mixed' AND r.codigo='CAJERO'",
          second);
      long category =
          j.queryForObject(
              "INSERT INTO categorias_insumo(nombre) VALUES('Retiro') RETURNING id", Long.class);
      long ingredient =
          j.queryForObject(
              "INSERT INTO insumos(categoria_id,unidad_medida_id,codigo,nombre,naturaleza) SELECT ?,id,'RETIRO','Insumo','CRUDO' FROM unidades_medida WHERE codigo='UNIDAD' RETURNING id",
              Long.class,
              category);
      j.update(
          "INSERT INTO movimientos_inventario(sucursal_id,insumo_id,usuario_id,tipo_movimiento,cantidad,costo_unitario_aplicado,motivo,clave_idempotencia,costo_confirmado) SELECT ?,?,id,'APERTURA',10,8,'Saldo anterior',gen_random_uuid(),true FROM usuarios WHERE usuario='owner'",
          first,
          ingredient);
      var credentials = j.queryForList("SELECT id,usuario,clave_hash FROM usuarios ORDER BY id");
      var unrelated =
          j.queryForList("SELECT * FROM usuarios WHERE usuario IN ('owner','cashier') ORDER BY id");
      var revisions =
          j.queryForList(
              "SELECT id,version_acceso FROM usuarios WHERE usuario IN ('kitchen','mixed') ORDER BY id");
      var assignments =
          j.queryForList(
              "SELECT usuario_id,sucursal_id,rol_id FROM usuario_sucursales ORDER BY usuario_id,sucursal_id");
      var movements = j.queryForList("SELECT * FROM movimientos_inventario ORDER BY id");
      var stock =
          j.queryForList("SELECT * FROM inventario_sucursal ORDER BY sucursal_id,insumo_id");
      // Esta regresion comprueba exclusivamente V114 -> V115, sin aplicar cambios posteriores.
      var flyway =
          Flyway.configure().dataSource(source).locations("classpath:db/v3").target("115").load();
      assertThat(flyway.migrate().migrationsExecuted).isEqualTo(1);
      flyway.validate();
      assertThat(j.queryForList("SELECT id,usuario,clave_hash FROM usuarios ORDER BY id"))
          .isEqualTo(credentials);
      assertThat(
              j.queryForList(
                  "SELECT * FROM usuarios WHERE usuario IN ('owner','cashier') ORDER BY id"))
          .isEqualTo(unrelated);
      assertThat(
              j.queryForList(
                  "SELECT usuario_id,sucursal_id,rol_id FROM usuario_sucursales ORDER BY usuario_id,sucursal_id"))
          .isEqualTo(assignments);
      assertThat(
              j.queryForObject(
                  "SELECT activo FROM usuarios WHERE usuario='kitchen'", Boolean.class))
          .isFalse();
      assertThat(
              j.queryForObject("SELECT activo FROM usuarios WHERE usuario='mixed'", Boolean.class))
          .isTrue();
      for (var previous : revisions) {
        assertThat(
                j.queryForObject(
                    "SELECT version_acceso FROM usuarios WHERE id=?",
                    Long.class,
                    previous.get("id")))
            .isEqualTo(((Number) previous.get("version_acceso")).longValue() + 1);
      }
      assertThat(
              j.queryForObject(
                  "SELECT count(*) FROM usuario_sucursales us JOIN roles r ON r.id=us.rol_id WHERE r.codigo='COCINA' AND us.activo",
                  Long.class))
          .isZero();
      assertThat(
              j.queryForObject(
                  "SELECT count(*) FROM usuario_sucursales us JOIN roles r ON r.id=us.rol_id WHERE r.codigo<>'COCINA' AND us.activo",
                  Long.class))
          .isEqualTo(3);
      assertThat(j.queryForList("SELECT * FROM movimientos_inventario ORDER BY id"))
          .isEqualTo(movements);
      assertThat(j.queryForList("SELECT * FROM inventario_sucursal ORDER BY sucursal_id,insumo_id"))
          .isEqualTo(stock);
      assertThat(j.queryForObject("SELECT count(*) FROM ordenes", Long.class)).isZero();
      String audit =
          j.queryForObject(
              "SELECT jsonb_agg(datos_nuevos)::text FROM registro_eventos_auditoria WHERE datos_nuevos->>'migracion'='V115'",
              String.class);
      assertThat(audit).doesNotContain("clave_hash", "password");
      assertThat(
              j.queryForObject(
                  "SELECT count(*) FROM registro_eventos_auditoria WHERE datos_nuevos->>'migracion'='V115'",
                  Long.class))
          .isEqualTo(2);
      assertThat(flyway.migrate().migrationsExecuted).isZero();
    }
  }
}
