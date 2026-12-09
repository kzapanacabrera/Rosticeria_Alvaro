-- Evolución incremental. Atención sin identificación personal, confirmada por el dueño.
INSERT INTO roles(codigo,nombre,descripcion) VALUES
 ('MOSTRADOR','Mostrador sin identificación','Cuenta técnica sin acceso de inicio de sesión. No representa a un cajero identificado.');
INSERT INTO rol_permisos(rol_id,permiso_id)
 SELECT r.id,p.id FROM roles r CROSS JOIN permisos p WHERE r.codigo='MOSTRADOR'
 AND p.codigo IN ('CREAR_ORDEN','COBRAR_ORDEN','ABRIR_TURNO_CAJA','OPERAR_INVENTARIO');

CREATE TABLE cuentas_mostrador (
 sucursal_id bigint PRIMARY KEY REFERENCES sucursales ON DELETE RESTRICT,
 usuario_id bigint NOT NULL UNIQUE REFERENCES usuarios ON DELETE RESTRICT,
 created_at timestamptz NOT NULL DEFAULT now(),
 FOREIGN KEY(usuario_id,sucursal_id) REFERENCES usuario_sucursales ON DELETE RESTRICT
);
ALTER TABLE turnos_caja ADD COLUMN clave_apertura uuid UNIQUE;
ALTER TABLE tandas_spiedo ADD COLUMN clave_operacion uuid UNIQUE;

-- El navegador usa la impresora instalada en Windows; no se inventa una IP de impresora.
ALTER TABLE trabajos_impresion ADD COLUMN destino varchar(15) NOT NULL DEFAULT 'TCP'
 CHECK(destino IN ('TCP','NAVEGADOR'));
ALTER TABLE trabajos_impresion ALTER COLUMN impresora_id DROP NOT NULL;
ALTER TABLE trabajos_impresion ADD CONSTRAINT ck_destino_impresion CHECK(
 (destino='TCP' AND impresora_id IS NOT NULL) OR
 (destino='NAVEGADOR' AND impresora_id IS NULL));

CREATE TABLE ventas_mostrador_operaciones (
 clave uuid PRIMARY KEY,
 sucursal_id bigint NOT NULL REFERENCES sucursales ON DELETE RESTRICT,
 orden_id bigint NOT NULL UNIQUE,
 turno_caja_id bigint NOT NULL,
 solicitud jsonb NOT NULL,
 ticket jsonb NOT NULL,
 trabajo_impresion_id bigint NOT NULL UNIQUE REFERENCES trabajos_impresion ON DELETE RESTRICT,
 created_at timestamptz NOT NULL DEFAULT now(),
 FOREIGN KEY(orden_id,sucursal_id) REFERENCES ordenes(id,sucursal_id) ON DELETE RESTRICT,
 FOREIGN KEY(turno_caja_id,sucursal_id) REFERENCES turnos_caja(id,sucursal_id) ON DELETE RESTRICT
);
CREATE INDEX idx_mostrador_sucursal_fecha ON ventas_mostrador_operaciones(sucursal_id,created_at DESC,orden_id DESC);
CREATE TRIGGER trg_mostrador_operacion_inmutable BEFORE UPDATE OR DELETE ON ventas_mostrador_operaciones
 FOR EACH ROW EXECUTE FUNCTION fn_inmutable();
