-- SOLO PRUEBAS sobre una instalacion V3 VACIA. Todos los datos se revierten.
-- psql -v ON_ERROR_STOP=1 -f PRUEBAS_MODELO_V3.sql
BEGIN;
CREATE FUNCTION pg_temp.verificar(p_ok boolean,p_mensaje text) RETURNS void LANGUAGE plpgsql AS $$ BEGIN
 IF p_ok IS DISTINCT FROM true THEN RAISE EXCEPTION 'FALLO: %',p_mensaje; END IF;
 RAISE NOTICE 'OK: %',p_mensaje;
END $$;
CREATE FUNCTION pg_temp.rechazar(p_sql text,p_mensaje text) RETURNS void LANGUAGE plpgsql AS $$
DECLARE fallo boolean=false; BEGIN
 BEGIN EXECUTE p_sql; EXCEPTION WHEN OTHERS THEN fallo=true; RAISE NOTICE 'Rechazo esperado: %',SQLERRM; END;
 IF NOT fallo THEN RAISE EXCEPTION 'FALLO: se acepto %',p_mensaje; END IF;
 RAISE NOTICE 'OK: %',p_mensaje;
END $$;
INSERT INTO empresa(razon_social,nombre_comercial,nit_ci,direccion_legal) VALUES('Prueba','Prueba','TEST-1','Prueba');
INSERT INTO sucursales(empresa_id,codigo,nombre,direccion) VALUES(1,'T1','Prueba 1','Prueba'),(1,'T2','Prueba 2','Prueba');
INSERT INTO usuarios(nombre_completo,usuario,clave_hash) VALUES
 ('Admin prueba','prueba_admin',crypt(gen_random_uuid()::text,gen_salt('bf'))),
 ('Auditor prueba','prueba_auditor',crypt(gen_random_uuid()::text,gen_salt('bf'))),
 ('Cajero prueba','prueba_cajero',crypt(gen_random_uuid()::text,gen_salt('bf')));
INSERT INTO usuario_sucursales(usuario_id,sucursal_id,rol_id)
 SELECT u.id,1,r.id FROM usuarios u JOIN roles r ON r.codigo=CASE WHEN u.id=3 THEN 'CAJERO' ELSE 'ADMIN' END;
INSERT INTO categorias_insumo(nombre) VALUES('Prueba');
INSERT INTO proveedores(razon_social,nit_ci) VALUES('Proveedor prueba','PROV-TEST');
INSERT INTO insumos(categoria_id,unidad_medida_id,codigo,nombre,naturaleza,controla_tandas) VALUES
 (1,1,'CRUDO-TEST','Pollo crudo','CRUDO',false),(1,1,'COCIDO-TEST','Pollo cocido','ELABORADO',true),
 (1,2,'PAPA-TEST','Papa','CRUDO',false),(1,1,'CAJA-TEST','Caja','ENVASE',false);
INSERT INTO insumo_presentaciones(insumo_id,nombre,unidad_compra_id,factor_a_unidad_base) VALUES
 (1,'Docena',4,12),(3,'Kg',2,1),(4,'Unidad',1,1);
INSERT INTO compras(sucursal_id,proveedor_id,usuario_id,documento_proveedor,fecha_documento)
 VALUES(1,1,1,'TEST-COMPRA',current_date);
INSERT INTO compra_detalles(compra_id,sucursal_id,insumo_id,presentacion_id,presentacion_nombre,cantidad_compra,factor_a_unidad_base,precio_unitario_compra)
 VALUES(1,1,1,(SELECT id FROM insumo_presentaciones WHERE insumo_id=1 AND nombre='Docena'),'Docena',2,12,240),
 (1,1,3,(SELECT id FROM insumo_presentaciones WHERE insumo_id=3 AND nombre='Kg'),'Kg',10,1,4),
 (1,1,4,(SELECT id FROM insumo_presentaciones WHERE insumo_id=4 AND nombre='Unidad'),'Unidad',100,1,0.5);
UPDATE compras SET estado='RECIBIDA' WHERE id=1;
SELECT pg_temp.verificar((SELECT stock_actual=24 AND costo_unitario_promedio=20 FROM inventario_sucursal WHERE insumo_id=1 AND sucursal_id=1),'Compra actualiza stock y costo base');
SELECT pg_temp.verificar((SELECT count(*)=3 FROM v_historial_costos_proveedor),'Historial de costos por proveedor');
SELECT pg_temp.rechazar($q$UPDATE compras SET estado='RECIBIDA' WHERE id=1$q$,'No recibir compra dos veces');
SELECT pg_temp.rechazar($q$UPDATE compra_detalles SET cantidad_compra=3 WHERE id=1$q$,'No editar compra recibida');
SELECT pg_temp.rechazar($q$UPDATE inventario_sucursal SET stock_actual=900 WHERE insumo_id=1$q$,'No alterar stock directamente');
INSERT INTO tandas_spiedo(sucursal_id,usuario_spiedero_id,insumo_pollo_crudo_id,insumo_pollo_cocido_id,numero_tanda,horno_identificador,espadas_cargadas,pollos_por_espada,total_pollos_crudos_cargados)
 VALUES(1,1,1,2,'TEST-TANDA','H1',4,6,24);
INSERT INTO tanda_consumos(tanda_id,sucursal_id,insumo_id,cantidad) VALUES(1,1,1,24);
UPDATE tandas_spiedo SET estado='EN_FUEGO' WHERE id=1;
SELECT pg_temp.verificar((SELECT stock_actual=0 FROM inventario_sucursal WHERE insumo_id=1 AND sucursal_id=1),'Crudo descontado una vez al cargar tanda');
UPDATE tandas_spiedo SET pollos_listos_para_venta=24,estado='LISTO_DESPACHO' WHERE id=1;
SELECT pg_temp.verificar((SELECT stock_actual=24 AND costo_unitario_promedio=20 FROM inventario_sucursal WHERE insumo_id=2 AND sucursal_id=1),'Produccion incorpora cocido y su costo');
SELECT pg_temp.rechazar($q$UPDATE tandas_spiedo SET pollos_vendidos=30 WHERE id=1$q$,'No falsificar contadores de tanda');
INSERT INTO categorias_producto(codigo,nombre) VALUES('TEST','Prueba');
INSERT INTO productos(categoria_id,codigo,nombre) VALUES(1,'CUARTO-TEST','Cuarto prueba');
INSERT INTO productos_sucursal(sucursal_id,producto_id,precio_venta) VALUES(1,1,25);
INSERT INTO recetas(producto_id,version) VALUES(1,1);
INSERT INTO recetas_escandallo(receta_id,insumo_id,cantidad_neta,aplica_modalidad) VALUES
 (1,2,0.25,'TODAS'),(1,3,0.18,'TODAS'),(1,4,1,'PARA_LLEVAR');
UPDATE recetas SET estado='PUBLICADA' WHERE id=1;
SELECT pg_temp.rechazar($q$UPDATE recetas_escandallo SET cantidad_neta=9 WHERE id=1$q$,'No editar receta historica');
INSERT INTO cajas(sucursal_id,codigo,nombre) VALUES(1,'C1','Caja prueba');
INSERT INTO turnos_caja(sucursal_id,caja_id,usuario_id,monto_apertura) VALUES(1,1,1,200);
INSERT INTO ordenes(sucursal_id,canal_venta_id,usuario_cajero_id,numero_comanda,modalidad) VALUES(1,2,1,'','PARA_LLEVAR');
INSERT INTO orden_detalles(orden_id,sucursal_id,producto_id,receta_id,producto_nombre_aplicado,cantidad,precio_unitario)
 VALUES(1,1,1,1,'Cuarto prueba',1,25);
SELECT fn_consumir_detalle(1,1);
SET CONSTRAINTS ALL IMMEDIATE;
SELECT pg_temp.verificar((SELECT stock_actual=0 FROM inventario_sucursal WHERE sucursal_id=1 AND insumo_id=1),'Venta NO vuelve a descontar pollo crudo');
SELECT pg_temp.verificar((SELECT stock_actual=23.75 FROM inventario_sucursal WHERE sucursal_id=1 AND insumo_id=2),'Venta descuenta cocido');
SELECT pg_temp.verificar((SELECT pollos_vendidos=0.25 FROM tandas_spiedo WHERE id=1),'Venta asignada a tanda');
SELECT pg_temp.verificar((SELECT costo_insumos_historico=6.22 FROM v_rentabilidad_orden_admin WHERE orden_id=1),'Costo historico de receta aplicado');
SELECT pg_temp.rechazar($q$SELECT fn_consumir_detalle(1,1)$q$,'No consumir dos veces');
INSERT INTO orden_pagos(orden_id,sucursal_id,turno_caja_id,forma_pago_id,usuario_id,clave_idempotencia,tipo_agrupacion,monto_pagado,monto_recibido)
 VALUES(1,1,1,1,1,'00000000-0000-0000-0000-000000000001','EFECTIVO',10,50);
INSERT INTO orden_pagos(orden_id,sucursal_id,turno_caja_id,forma_pago_id,usuario_id,clave_idempotencia,tipo_agrupacion,monto_pagado,monto_recibido,referencia_transaccion)
 VALUES(1,1,1,2,1,'00000000-0000-0000-0000-000000000002','QR',15,15,'TEST-QR');
SELECT pg_temp.verificar((SELECT total_cobrado=25 AND estado_pago='PAGADO' FROM v_totales_orden WHERE orden_id=1),'Pago mixto completo');
SELECT pg_temp.verificar((SELECT cambio_devuelto=40 FROM orden_pagos WHERE id=1),'Vuelto calculado');
SELECT pg_temp.verificar((SELECT monto_esperado=210 FROM v_saldos_turno_medios WHERE turno_caja_id=1 AND tipo_agrupacion='EFECTIVO'),'Caja suma solo efectivo aplicado');
SELECT pg_temp.rechazar($q$INSERT INTO orden_pagos(orden_id,sucursal_id,turno_caja_id,forma_pago_id,usuario_id,clave_idempotencia,tipo_agrupacion,monto_pagado,monto_recibido) VALUES(1,1,1,1,1,gen_random_uuid(),'EFECTIVO',1,1)$q$,'No sobrecobrar');
SELECT pg_temp.rechazar($q$UPDATE orden_detalles SET precio_unitario=1 WHERE id=1$q$,'No cambiar precio cobrado');
SELECT pg_temp.rechazar($q$UPDATE ordenes SET descuento=1,usuario_autorizo_descuento_id=1 WHERE id=1$q$,'No cambiar descuento cobrado');
UPDATE ordenes SET estado_cuenta='CERRADA' WHERE id=1;
SELECT pg_temp.rechazar($q$UPDATE ordenes SET estado_cuenta='CANCELADA',estado_comanda='CANCELADO',usuario_cancelo_id=1,fecha_cancelacion=now(),motivo_cancelacion='Prueba' WHERE id=1$q$,'No cancelar reteniendo dinero');
INSERT INTO devoluciones_pago(pago_id,sucursal_id,turno_caja_id,usuario_id,usuario_autorizo_id,monto,forma_pago_id,tipo_agrupacion,motivo,clave_idempotencia)
 VALUES(1,1,1,1,1,10,1,'EFECTIVO','Cancelacion prueba',gen_random_uuid());
INSERT INTO devoluciones_pago(pago_id,sucursal_id,turno_caja_id,usuario_id,usuario_autorizo_id,monto,forma_pago_id,tipo_agrupacion,motivo,referencia_transaccion,clave_idempotencia)
 VALUES(2,1,1,1,1,15,2,'QR','Cancelacion prueba','DEV-QR',gen_random_uuid());
SELECT pg_temp.rechazar($q$INSERT INTO devoluciones_pago(pago_id,sucursal_id,turno_caja_id,usuario_id,usuario_autorizo_id,monto,forma_pago_id,tipo_agrupacion,motivo,clave_idempotencia) VALUES(1,1,1,1,1,1,1,'EFECTIVO','Exceso',gen_random_uuid())$q$,'No devolver mas de lo cobrado');
SELECT fn_cancelar_orden(1,1,'Comida ya servida');
SELECT pg_temp.verificar((SELECT count(*)=3 FROM registro_mermas WHERE orden_cancelada_id=1),'Cancelacion registra todos los componentes preparados');
SELECT pg_temp.verificar((SELECT stock_actual=23.75 FROM inventario_sucursal WHERE sucursal_id=1 AND insumo_id=2),'Merma servida no descuenta dos veces');
INSERT INTO registro_mermas(sucursal_id,usuario_id,insumo_id,tipo_merma_id,tanda_spiedo_id,cantidad,costo_unitario,tratamiento_stock,observacion_motivo)
 VALUES(1,1,2,2,1,1,0,'DESCONTAR','Pollo quemado');
SELECT pg_temp.verificar((SELECT stock_actual=22.75 FROM inventario_sucursal WHERE sucursal_id=1 AND insumo_id=2),'Merma no servida descuenta cocido');
SELECT pg_temp.verificar((SELECT pollos_mermados=1 FROM tandas_spiedo WHERE id=1),'Merma vinculada a tanda');
SELECT pg_temp.rechazar($q$UPDATE turnos_caja SET estado='CERRADO',usuario_cerro_id=1 WHERE id=1$q$,'No cerrar sin cuatro conteos');
INSERT INTO arqueos_medios_pago(turno_caja_id,tipo_agrupacion,monto_declarado) VALUES(1,'EFECTIVO',150),(1,'QR',50),(1,'TARJETA',0),(1,'OTRO',0);
UPDATE turnos_caja SET estado='CERRADO',usuario_cerro_id=1 WHERE id=1;
SELECT pg_temp.verificar((SELECT diferencia=-50 FROM arqueos_medios_pago WHERE turno_caja_id=1 AND tipo_agrupacion='EFECTIVO'),'Detecta faltante efectivo');
SELECT pg_temp.verificar((SELECT diferencia=50 FROM arqueos_medios_pago WHERE turno_caja_id=1 AND tipo_agrupacion='QR'),'Detecta sobrante QR');
SELECT pg_temp.verificar((SELECT diagnostico_global='CON_DIFERENCIAS' FROM v_auditoria_arqueos_ciegos WHERE turno_id=1),'No compensa diferencias entre medios');
SELECT pg_temp.rechazar($q$UPDATE arqueos_medios_pago SET monto_declarado=200 WHERE turno_caja_id=1$q$,'Conteo cerrado inmutable');
SELECT pg_temp.rechazar($q$UPDATE turnos_caja SET estado='ABIERTO',fecha_cierre=NULL,usuario_cerro_id=NULL WHERE id=1$q$,'No reabrir turno');
SELECT pg_temp.rechazar($q$UPDATE turnos_caja SET estado='AUDITADO',usuario_audito_id=1 WHERE id=1$q$,'No auditar el propio turno');
UPDATE turnos_caja SET estado='AUDITADO',usuario_audito_id=2 WHERE id=1;
SELECT pg_temp.verificar((SELECT count(*)>20 FROM registro_eventos_auditoria),'Auditoria automatica');
SELECT pg_temp.rechazar($q$DELETE FROM registro_eventos_auditoria$q$,'Auditoria no borrable por DML');
SELECT pg_temp.rechazar($q$INSERT INTO movimientos_caja(turno_caja_id,sucursal_id,usuario_id,usuario_autorizo_id,tipo,monto,concepto,clave_idempotencia) VALUES(1,1,1,1,'RETIRO_PROPIETARIO',1,'Prueba',gen_random_uuid())$q$,'Turno cerrado no acepta movimientos');
-- Variantes congeladas, stock por modalidad y acceso entre sucursales.
INSERT INTO mesas(sucursal_id,numero_mesa,capacidad_personas) VALUES(2,'AJENA',4);
SELECT pg_temp.rechazar($q$INSERT INTO ordenes(sucursal_id,canal_venta_id,usuario_cajero_id,mesa_id,numero_comanda,modalidad) VALUES(1,1,1,1,'AJENA','SALON')$q$,'No vincular mesa de otra sucursal');
INSERT INTO turnos_caja(sucursal_id,caja_id,usuario_id,monto_apertura) VALUES(1,1,1,200);
INSERT INTO ordenes(sucursal_id,canal_venta_id,usuario_cajero_id,numero_comanda,modalidad) VALUES(1,1,1,'TEST-SALON','SALON');
INSERT INTO orden_detalles(orden_id,sucursal_id,producto_id,receta_id,producto_nombre_aplicado,cantidad,precio_unitario)
 SELECT id,1,1,1,'Cuarto con extra papa',1,28 FROM ordenes WHERE numero_comanda='TEST-SALON';
INSERT INTO modificadores(nombre) VALUES('Extra papa');
INSERT INTO producto_modificadores VALUES(1,1);
INSERT INTO modificador_insumos VALUES(1,3,0.1);
INSERT INTO orden_detalle_modificadores(orden_detalle_id,modificador_id,nombre_aplicado,precio_adicional_aplicado)
 SELECT d.id,1,'Extra papa',3 FROM orden_detalles d JOIN ordenes o ON o.id=d.orden_id WHERE o.numero_comanda='TEST-SALON';
UPDATE modificador_insumos SET cantidad_delta=0.5 WHERE modificador_id=1;
SELECT fn_consumir_detalle(d.id,1) FROM orden_detalles d JOIN ordenes o ON o.id=d.orden_id WHERE o.numero_comanda='TEST-SALON';
SELECT pg_temp.verificar((SELECT stock_actual=99 FROM inventario_sucursal WHERE sucursal_id=1 AND insumo_id=4),'Salon no consume caja termica');
SELECT pg_temp.verificar((SELECT stock_actual=9.54 FROM inventario_sucursal WHERE sucursal_id=1 AND insumo_id=3),'Extra papa usa cantidad historica, no catalogo modificado');
-- Delivery exige datos historicos y deduplica pedidos.
INSERT INTO integraciones_delivery(sucursal_id,codigo,nombre) VALUES(1,'TEST','Plataforma prueba');
INSERT INTO ordenes(sucursal_id,canal_venta_id,usuario_cajero_id,numero_comanda,modalidad,porcentaje_comision_aplicado)
 VALUES(1,3,1,'TEST-DELIVERY','PARA_LLEVAR',10);
INSERT INTO orden_detalles(orden_id,sucursal_id,producto_id,receta_id,producto_nombre_aplicado,cantidad,precio_unitario)
 SELECT id,1,1,1,'Cuarto',1,25 FROM ordenes WHERE numero_comanda='TEST-DELIVERY';
SELECT pg_temp.rechazar($q$INSERT INTO orden_pagos(orden_id,sucursal_id,turno_caja_id,forma_pago_id,usuario_id,clave_idempotencia,tipo_agrupacion,monto_pagado,monto_recibido,referencia_transaccion)
 SELECT id,1,2,2,1,gen_random_uuid(),'QR',25,25,'SIN-DIRECCION' FROM ordenes WHERE numero_comanda='TEST-DELIVERY'$q$,'Delivery sin direccion no se cobra');
INSERT INTO orden_entregas(orden_id,sucursal_id,integracion_id,codigo_pedido_externo,destinatario_nombre,telefono_contacto,direccion_entrega,costo_envio_cobrado)
 SELECT id,1,1,'EXT-1','Cliente historico','70000000','Direccion aplicada',10 FROM ordenes WHERE numero_comanda='TEST-DELIVERY';
SELECT pg_temp.verificar((SELECT total_cliente=35 AND comision_canal=2.5 FROM v_totales_orden v JOIN ordenes o ON o.id=v.orden_id WHERE o.numero_comanda='TEST-DELIVERY'),'Envio y comision distinguidos del precio de productos');
INSERT INTO orden_pagos(orden_id,sucursal_id,turno_caja_id,forma_pago_id,usuario_id,clave_idempotencia,tipo_agrupacion,monto_pagado,monto_recibido,referencia_transaccion)
 SELECT id,1,2,2,1,'00000000-0000-0000-0000-000000000003','QR',35,35,'TEST-DELIVERY-QR' FROM ordenes WHERE numero_comanda='TEST-DELIVERY';
SELECT pg_temp.rechazar($q$UPDATE orden_entregas SET direccion_entrega='Direccion alterada' WHERE codigo_pedido_externo='EXT-1'$q$,'Domicilio cobrado historico');
SELECT pg_temp.rechazar($q$INSERT INTO devoluciones_pago(pago_id,sucursal_id,turno_caja_id,usuario_id,usuario_autorizo_id,monto,forma_pago_id,tipo_agrupacion,motivo,clave_idempotencia)
 SELECT p.id,1,2,3,3,1,1,'EFECTIVO','Sin permiso',gen_random_uuid() FROM orden_pagos p JOIN ordenes o ON o.id=p.orden_id WHERE o.numero_comanda='TEST-DELIVERY'$q$,'Cajero no autoriza devolucion');
SELECT pg_temp.rechazar($q$INSERT INTO orden_pagos(orden_id,sucursal_id,turno_caja_id,forma_pago_id,usuario_id,clave_idempotencia,tipo_agrupacion,monto_pagado,monto_recibido)
 SELECT id,1,2,1,1,'00000000-0000-0000-0000-000000000003','EFECTIVO',1,1 FROM ordenes WHERE numero_comanda='TEST-SALON'$q$,'Idempotencia impide reutilizar clave de operacion');
SET CONSTRAINTS ALL DEFERRED;
INSERT INTO delivery_liquidaciones(integracion_id,sucursal_id,referencia,fecha_liquidacion,importe_recibido) VALUES(1,1,'LIQ-1',current_date,30);
INSERT INTO delivery_liquidacion_detalles(liquidacion_id,integracion_id,sucursal_id,orden_id,importe_bruto,comision)
 SELECT 1,1,1,id,35,5 FROM ordenes WHERE numero_comanda='TEST-DELIVERY';
SET CONSTRAINTS ALL IMMEDIATE;
SELECT pg_temp.verificar((SELECT importe_neto=30 FROM delivery_liquidacion_detalles WHERE liquidacion_id=1),'Liquidacion conciliada');
INSERT INTO arqueos_medios_pago(turno_caja_id,tipo_agrupacion,monto_declarado) VALUES(2,'EFECTIVO',200),(2,'QR',35),(2,'TARJETA',0),(2,'OTRO',0);
UPDATE turnos_caja SET estado='CERRADO',usuario_cerro_id=1 WHERE id=2;
INSERT INTO turnos_caja(sucursal_id,caja_id,usuario_id,monto_apertura) VALUES(1,1,1,0);
INSERT INTO devoluciones_pago(pago_id,sucursal_id,turno_caja_id,usuario_id,usuario_autorizo_id,monto,forma_pago_id,tipo_agrupacion,motivo,referencia_transaccion,clave_idempotencia)
 SELECT p.id,1,3,1,1,5,2,'QR','Devolucion en turno posterior','DEV-POSTERIOR',gen_random_uuid()
 FROM orden_pagos p JOIN ordenes o ON o.id=p.orden_id WHERE o.numero_comanda='TEST-DELIVERY';
SELECT pg_temp.verificar((SELECT monto_esperado=-5 FROM v_saldos_turno_medios WHERE turno_caja_id=3 AND tipo_agrupacion='QR'),'Devolucion posterior afecta turno real');
INSERT INTO arqueos_medios_pago(turno_caja_id,tipo_agrupacion,monto_declarado) VALUES(3,'EFECTIVO',0),(3,'QR',-5),(3,'TARJETA',0),(3,'OTRO',0);
UPDATE turnos_caja SET estado='CERRADO',usuario_cerro_id=1 WHERE id=3;
SELECT pg_temp.verificar((SELECT diagnostico_global='CUADRE_PERFECTO' FROM v_auditoria_arqueos_ciegos WHERE turno_id=3),'Cierre de reembolsos digitales netos negativos');
SET CONSTRAINTS ALL IMMEDIATE;
ROLLBACK;
