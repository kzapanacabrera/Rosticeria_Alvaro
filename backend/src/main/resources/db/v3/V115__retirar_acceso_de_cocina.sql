-- El rol se conserva solo como referencia historica; no se borran personas ni documentos.
SELECT pg_advisory_xact_lock(754419003001);
CREATE TEMP TABLE usuarios_cocina_v115 ON COMMIT DROP AS
 SELECT DISTINCT u.id,u.activo,u.version_acceso
 FROM usuarios u JOIN usuario_sucursales us ON us.usuario_id=u.id
 JOIN roles r ON r.id=us.rol_id WHERE r.codigo='COCINA' AND us.activo;
UPDATE usuario_sucursales us SET activo=false
 FROM roles r WHERE r.id=us.rol_id AND r.codigo='COCINA' AND us.activo;
UPDATE usuarios u SET version_acceso=u.version_acceso+1,
 activo=u.activo AND EXISTS(
  SELECT 1 FROM usuario_sucursales us JOIN roles r ON r.id=us.rol_id
  JOIN sucursales s ON s.id=us.sucursal_id JOIN empresa e ON e.id=s.empresa_id
  WHERE us.usuario_id=u.id AND us.activo AND r.codigo<>'COCINA' AND s.activa AND e.activo)
 WHERE u.id IN (SELECT id FROM usuarios_cocina_v115);
-- Proyeccion explicita sin hashes, correos ni claves en la auditoria.
INSERT INTO registro_eventos_auditoria(sucursal_id,usuario_id,tabla_afectada,registro_id,accion,datos_anteriores,datos_nuevos)
 SELECT NULL,NULL,'usuarios',u.id::text,'UPDATE',
 jsonb_build_object('activo',old.activo,'version_acceso',old.version_acceso),
 jsonb_build_object('activo',u.activo,'version_acceso',u.version_acceso,'motivo','Retiro del rol de cocina solicitado por el dueño','migracion','V115')
 FROM usuarios u JOIN usuarios_cocina_v115 old ON old.id=u.id;
