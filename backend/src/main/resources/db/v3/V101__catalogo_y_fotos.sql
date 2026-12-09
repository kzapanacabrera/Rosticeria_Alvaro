-- Evolucion de V3: no sustituye ni modifica la instalacion aprobada V100.
INSERT INTO permisos(codigo,modulo,descripcion) VALUES
 ('VER_CATALOGO','CATALOGO','Consultar productos y precios publicos'),
 ('GESTIONAR_PRECIOS','CATALOGO','Configurar precios en la sucursal asignada'),
 ('GESTIONAR_CATALOGO','CATALOGO','Administrar el catalogo compartido y sus recetas');
INSERT INTO rol_permisos(rol_id,permiso_id)
 SELECT r.id,p.id FROM roles r CROSS JOIN permisos p
 WHERE p.codigo='VER_CATALOGO' AND r.codigo IN ('ADMIN','GERENTE','CAJERO','COCINA');
INSERT INTO rol_permisos(rol_id,permiso_id)
 SELECT r.id,p.id FROM roles r CROSS JOIN permisos p
 WHERE r.codigo='ADMIN' AND p.codigo IN ('GESTIONAR_PRECIOS','GESTIONAR_CATALOGO');

ALTER TABLE insumos ADD COLUMN imagen_url text;
ALTER TABLE recetas ADD COLUMN revision bigint NOT NULL DEFAULT 0 CHECK(revision>=0);
CREATE TABLE catalogo_imagenes (
 id uuid PRIMARY KEY,
 contenido bytea NOT NULL CHECK(octet_length(contenido) BETWEEN 1 AND 2097152),
 created_at timestamptz NOT NULL DEFAULT now()
);
COMMENT ON TABLE catalogo_imagenes IS 'Fotos JPEG normalizadas; productos.imagen_url e insumos.imagen_url conservan la referencia. Incluidas en el backup PostgreSQL.';
CREATE TRIGGER trg_auditoria AFTER INSERT OR UPDATE OR DELETE ON productos
 FOR EACH ROW EXECUTE FUNCTION fn_auditar();
CREATE TRIGGER trg_auditoria AFTER INSERT OR UPDATE OR DELETE ON insumos
 FOR EACH ROW EXECUTE FUNCTION fn_auditar();
