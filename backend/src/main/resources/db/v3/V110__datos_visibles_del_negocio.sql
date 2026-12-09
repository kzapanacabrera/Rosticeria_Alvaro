-- Retirar únicamente los rótulos exactos de la instalación inicial.
-- No cambia accesos, contraseñas, documentos históricos ni operaciones de dinero.
UPDATE sucursales SET nombre='Central' WHERE nombre='Central de pruebas';
UPDATE sucursales SET direccion='' WHERE direccion='Dirección ficticia de pruebas';
UPDATE empresa SET nombre_comercial='Rosticería Betty' WHERE nombre_comercial='Rosticería · Pruebas';
UPDATE usuarios SET nombre_completo=CASE nombre_completo WHEN 'duena · Pruebas' THEN 'Dueño' WHEN 'caja · Pruebas' THEN 'Caja' WHEN 'cocina · Pruebas' THEN 'Cocina' END
WHERE nombre_completo IN ('duena · Pruebas','caja · Pruebas','cocina · Pruebas') AND usuario IN ('duena.prueba','caja.prueba','cocina.prueba');
CREATE TRIGGER trg_auditoria_empresa AFTER UPDATE ON empresa FOR EACH ROW EXECUTE FUNCTION fn_auditar();
CREATE TRIGGER trg_auditoria_sucursal AFTER UPDATE ON sucursales FOR EACH ROW EXECUTE FUNCTION fn_auditar();
