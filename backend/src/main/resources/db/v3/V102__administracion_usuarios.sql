-- Administracion de identidades de la web; no crea roles de servidor PostgreSQL.
ALTER TABLE usuarios ADD COLUMN version_acceso bigint NOT NULL DEFAULT 0 CHECK(version_acceso>=0);
INSERT INTO permisos(codigo,modulo,descripcion)
 VALUES('GESTIONAR_USUARIOS','IDENTIDAD','Crear y administrar accesos de las personas');
INSERT INTO rol_permisos(rol_id,permiso_id)
 SELECT r.id,p.id FROM roles r CROSS JOIN permisos p
 WHERE r.codigo='ADMIN' AND p.codigo='GESTIONAR_USUARIOS';
