-- Control por ingrediente; registros anteriores conservan su comportamiento y cantidades.
ALTER TABLE insumos ADD COLUMN control_stock varchar(15) NOT NULL DEFAULT 'AUTOMATICO' CHECK(control_stock IN ('AUTOMATICO','MANUAL','SIN_CONTROL'));
ALTER TABLE orden_detalles ALTER COLUMN receta_id DROP NOT NULL;
ALTER TABLE compra_detalles ADD COLUMN afecta_inventario boolean NOT NULL DEFAULT true;
CREATE TABLE orden_control_inventario (
 detalle_id bigint PRIMARY KEY REFERENCES orden_detalles,
 sucursal_id bigint NOT NULL REFERENCES sucursales, usuario_id bigint NOT NULL,
 politicas jsonb NOT NULL, created_at timestamptz NOT NULL DEFAULT now(),
 FOREIGN KEY(usuario_id,sucursal_id) REFERENCES usuario_sucursales
);
CREATE TRIGGER trg_inmutable BEFORE UPDATE OR DELETE ON orden_control_inventario FOR EACH ROW EXECUTE FUNCTION fn_inmutable();
CREATE FUNCTION fn_control_preparacion() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF NOT EXISTS(SELECT 1 FROM orden_detalles d JOIN ordenes o ON o.id=d.orden_id WHERE d.id=NEW.detalle_id AND d.sucursal_id=NEW.sucursal_id AND o.estado_cuenta='ABIERTA') THEN RAISE EXCEPTION 'Preparacion fuera del local o de una orden abierta'; END IF;
 PERFORM fn_exigir_permiso(NEW.usuario_id,NEW.sucursal_id,'OPERAR_INVENTARIO');RETURN NEW;
END $$;
CREATE TRIGGER trg_validar BEFORE INSERT ON orden_control_inventario FOR EACH ROW EXECUTE FUNCTION fn_control_preparacion();
CREATE FUNCTION fn_politica_compra() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF NEW.estado='RECIBIDA' AND OLD.estado='BORRADOR' THEN
  PERFORM 1 FROM insumos WHERE id IN(SELECT insumo_id FROM compra_detalles WHERE compra_id=NEW.id) ORDER BY id FOR SHARE;
  UPDATE compra_detalles d SET afecta_inventario=(i.control_stock<>'SIN_CONTROL') FROM insumos i WHERE d.compra_id=NEW.id AND i.id=d.insumo_id;
 END IF;RETURN NEW;
END $$;
CREATE TRIGGER trg_a_politica_compra BEFORE UPDATE ON compras FOR EACH ROW EXECUTE FUNCTION fn_politica_compra();
CREATE OR REPLACE FUNCTION fn_compra_recibir() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE d compra_detalles%ROWTYPE; BEGIN
 IF NEW.estado='RECIBIDA' AND OLD.estado='BORRADOR' THEN
 FOR d IN SELECT * FROM compra_detalles WHERE compra_id=NEW.id AND afecta_inventario ORDER BY insumo_id LOOP
 INSERT INTO movimientos_inventario(sucursal_id,insumo_id,usuario_id,tipo_movimiento,cantidad,costo_unitario_aplicado,compra_detalle_id,motivo,clave_idempotencia)
 VALUES(NEW.sucursal_id,d.insumo_id,NEW.usuario_id,'COMPRA_PROVEEDOR',d.cantidad_base,round(d.total_linea/d.cantidad_base,6),d.id,'Recepcion compra '||NEW.id,gen_random_uuid());
 END LOOP; END IF; RETURN NULL;
END $$;
CREATE OR REPLACE FUNCTION fn_detalle_editable() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_id bigint;o ordenes%ROWTYPE;v_receta text; BEGIN
 v_id=CASE WHEN TG_OP='DELETE' THEN OLD.orden_id ELSE NEW.orden_id END;
 IF TG_OP='UPDATE' AND (NEW.orden_id,NEW.sucursal_id) IS DISTINCT FROM (OLD.orden_id,OLD.sucursal_id) THEN RAISE EXCEPTION 'No mover una linea de orden'; END IF;
 UPDATE ordenes SET version=version+1 WHERE id=v_id RETURNING * INTO STRICT o;
 IF o.estado_cuenta<>'ABIERTA' OR EXISTS(SELECT 1 FROM orden_pagos WHERE orden_id=o.id) THEN RAISE EXCEPTION 'No editar una orden pagada, parcialmente pagada o cerrada'; END IF;
 IF TG_OP<>'INSERT' AND (EXISTS(SELECT 1 FROM orden_consumos WHERE orden_detalle_id=OLD.id) OR EXISTS(SELECT 1 FROM orden_control_inventario WHERE detalle_id=OLD.id)) THEN RAISE EXCEPTION 'Linea consumida inmutable'; END IF;
 IF NEW.receta_id IS NOT NULL AND (TG_OP='INSERT' OR (TG_OP='UPDATE' AND NEW.receta_id IS DISTINCT FROM OLD.receta_id)) THEN
 SELECT estado INTO STRICT v_receta FROM recetas WHERE id=NEW.receta_id FOR SHARE;
 IF v_receta<>'PUBLICADA' THEN RAISE EXCEPTION 'Seleccionar una receta publicada'; END IF;
 END IF;
 IF TG_OP<>'DELETE' AND NEW.descuento>0 THEN
 PERFORM fn_exigir_permiso(NEW.usuario_autorizo_descuento_id,NEW.sucursal_id,'AUTORIZAR_DESCUENTO'); END IF;
 IF TG_OP='DELETE' THEN RETURN OLD; END IF; RETURN NEW;
END $$;
CREATE OR REPLACE FUNCTION fn_modificador_elegido() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE d orden_detalles%ROWTYPE;o ordenes%ROWTYPE;op record; BEGIN
 SELECT * INTO STRICT d FROM orden_detalles WHERE id=NEW.orden_detalle_id FOR UPDATE;
 SELECT * INTO STRICT o FROM ordenes WHERE id=d.orden_id FOR UPDATE;
 IF o.estado_cuenta<>'ABIERTA' OR EXISTS(SELECT 1 FROM orden_pagos WHERE orden_id=o.id)
 OR EXISTS(SELECT 1 FROM orden_consumos WHERE orden_detalle_id=d.id) OR EXISTS(SELECT 1 FROM orden_control_inventario WHERE detalle_id=d.id) THEN RAISE EXCEPTION 'No agregar modificadores despues de cobrar o consumir'; END IF;
 SELECT pm.*,m.nombre INTO op FROM producto_modificadores pm JOIN modificadores m ON m.id=pm.modificador_id
 WHERE pm.producto_id=d.producto_id AND pm.modificador_id=NEW.modificador_id AND pm.activo AND m.activo FOR SHARE OF pm,m;
 IF NOT FOUND THEN RAISE EXCEPTION 'Modificador no permitido para este producto'; END IF;
 IF op.grupo_exclusion IS NOT NULL AND EXISTS(SELECT 1 FROM orden_detalle_modificadores elegida
 JOIN producto_modificadores pm ON pm.modificador_id=elegida.modificador_id AND pm.producto_id=d.producto_id
 WHERE elegida.orden_detalle_id=d.id AND pm.grupo_exclusion=op.grupo_exclusion) THEN
 RAISE EXCEPTION 'Elegir una sola preferencia del mismo grupo'; END IF;
 IF op.es_preferencia_mostrador THEN NEW.nombre_aplicado=op.nombre;NEW.precio_adicional_aplicado=0; END IF;
 RETURN NEW;
END $$;
CREATE OR REPLACE FUNCTION fn_copiar_modificador() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE d orden_detalles%ROWTYPE;v_modalidad text;op record;v_cantidad numeric;BEGIN
 SELECT * INTO STRICT d FROM orden_detalles WHERE id=NEW.orden_detalle_id;
 SELECT modalidad INTO STRICT v_modalidad FROM ordenes WHERE id=d.orden_id;
 SELECT * INTO STRICT op FROM producto_modificadores WHERE producto_id=d.producto_id AND modificador_id=NEW.modificador_id;
 IF d.receta_id IS NOT NULL AND op.modo_consumo IN ('OMITIR','SUSTITUIR') THEN
  SELECT sum(cantidad_bruta) INTO v_cantidad FROM recetas_escandallo
   WHERE receta_id=d.receta_id AND insumo_id=op.insumo_omitido_id AND aplica_modalidad IN ('TODAS',v_modalidad);
  IF coalesce(v_cantidad,0)<=0 THEN RAISE EXCEPTION 'El ingrediente a sustituir o retirar no forma parte de esta receta y modalidad'; END IF;
  INSERT INTO orden_modificador_insumos(seleccion_id,insumo_id,cantidad_delta_aplicada) VALUES(NEW.id,op.insumo_omitido_id,-v_cantidad);
 END IF;
 IF op.modo_consumo<>'OMITIR' THEN
  INSERT INTO orden_modificador_insumos(seleccion_id,insumo_id,cantidad_delta_aplicada)
  SELECT NEW.id,insumo_id,cantidad_delta FROM modificador_insumos WHERE modificador_id=NEW.modificador_id;
 END IF; RETURN NULL;
END $$;
CREATE OR REPLACE FUNCTION fn_consumir_detalle(p_detalle bigint,p_usuario bigint) RETURNS void LANGUAGE plpgsql AS $$
DECLARE d orden_detalles%ROWTYPE;o ordenes%ROWTYPE;r record;pol jsonb;BEGIN
 SELECT * INTO STRICT d FROM orden_detalles WHERE id=p_detalle;
 SELECT * INTO STRICT o FROM ordenes WHERE id=d.orden_id FOR UPDATE;
 IF EXISTS(SELECT 1 FROM orden_consumos WHERE orden_detalle_id=d.id) OR EXISTS(SELECT 1 FROM orden_control_inventario WHERE detalle_id=d.id) THEN RAISE EXCEPTION 'Detalle ya preparado'; END IF;
 PERFORM 1 FROM insumos WHERE id IN(SELECT insumo_id FROM recetas_escandallo WHERE receta_id=d.receta_id UNION SELECT mi.insumo_id FROM orden_modificador_insumos mi JOIN orden_detalle_modificadores m ON m.id=mi.seleccion_id WHERE m.orden_detalle_id=d.id) ORDER BY id FOR SHARE;
 SELECT coalesce(jsonb_object_agg(id::text,control_stock),'{}'::jsonb) INTO pol FROM insumos WHERE id IN(SELECT insumo_id FROM recetas_escandallo WHERE receta_id=d.receta_id UNION SELECT mi.insumo_id FROM orden_modificador_insumos mi JOIN orden_detalle_modificadores m ON m.id=mi.seleccion_id WHERE m.orden_detalle_id=d.id);
 INSERT INTO orden_control_inventario(detalle_id,sucursal_id,usuario_id,politicas) VALUES(d.id,d.sucursal_id,p_usuario,pol);
 FOR r IN SELECT i.id insumo_id,i.activo,i.control_stock,round(sum(x.q)*d.cantidad,6) cantidad FROM (
  SELECT insumo_id,cantidad_bruta q FROM recetas_escandallo WHERE receta_id=d.receta_id AND aplica_modalidad IN ('TODAS',o.modalidad)
  UNION ALL SELECT mi.insumo_id,mi.cantidad_delta_aplicada FROM orden_modificador_insumos mi JOIN orden_detalle_modificadores m ON m.id=mi.seleccion_id WHERE m.orden_detalle_id=d.id
 ) x JOIN insumos i ON i.id=x.insumo_id GROUP BY i.id ORDER BY i.id LOOP
  IF r.cantidad<0 THEN RAISE EXCEPTION 'Las opciones generan consumo negativo';END IF;
  IF r.control_stock<>'AUTOMATICO' OR r.cantidad=0 THEN CONTINUE;END IF;
  IF NOT r.activo THEN RAISE EXCEPTION 'Ingrediente automatico desactivado';END IF;
  INSERT INTO orden_consumos(orden_detalle_id,sucursal_id,insumo_id,usuario_id,cantidad,costo_unitario_aplicado,origen) VALUES(d.id,d.sucursal_id,r.insumo_id,p_usuario,r.cantidad,0,'RECETA');
 END LOOP;
END $$;
CREATE OR REPLACE FUNCTION fn_orden_estado() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v v_totales_orden%ROWTYPE; BEGIN
 IF TG_OP='INSERT' THEN
 IF NEW.estado_cuenta<>'ABIERTA' OR NEW.estado_comanda<>'PENDIENTE' THEN RAISE EXCEPTION 'Crear orden abierta y pendiente'; END IF;
 PERFORM fn_exigir_permiso(NEW.usuario_cajero_id,NEW.sucursal_id,'CREAR_ORDEN');
 IF NEW.descuento>0 THEN PERFORM fn_exigir_permiso(NEW.usuario_autorizo_descuento_id,NEW.sucursal_id,'AUTORIZAR_DESCUENTO'); END IF;
 IF NEW.numero_comanda IS NULL OR btrim(NEW.numero_comanda)='' THEN NEW.numero_comanda=fn_siguiente_comanda(NEW.sucursal_id); END IF;
 RETURN NEW; END IF;
 SELECT * INTO STRICT v FROM v_totales_orden WHERE orden_id=OLD.id;
 IF NEW.descuento>0 AND (NEW.descuento,NEW.usuario_autorizo_descuento_id) IS DISTINCT FROM
 (OLD.descuento,OLD.usuario_autorizo_descuento_id) THEN
 PERFORM fn_exigir_permiso(NEW.usuario_autorizo_descuento_id,NEW.sucursal_id,'AUTORIZAR_DESCUENTO'); END IF;
 IF (OLD.estado_cuenta<>'ABIERTA' OR v.total_cobrado>0) AND
 (to_jsonb(NEW)-ARRAY['estado_cuenta','estado_comanda','fecha_cancelacion','usuario_cancelo_id','motivo_cancelacion','fecha_despachado','notas_cliente_comanda','version','updated_at'])
 IS DISTINCT FROM
 (to_jsonb(OLD)-ARRAY['estado_cuenta','estado_comanda','fecha_cancelacion','usuario_cancelo_id','motivo_cancelacion','fecha_despachado','notas_cliente_comanda','version','updated_at']) THEN
 RAISE EXCEPTION 'Datos financieros congelados desde el primer pago o cierre'; END IF;
 IF OLD.estado_cuenta='CANCELADA' THEN RAISE EXCEPTION 'Orden cancelada inmutable'; END IF;
 IF NEW.estado_cuenta<>OLD.estado_cuenta THEN
 IF NEW.estado_cuenta='CERRADA' THEN
 IF OLD.estado_cuenta<>'ABIERTA' OR NOT EXISTS(SELECT 1 FROM orden_detalles WHERE orden_id=OLD.id)
 OR v.total_cobrado<>v.total_cliente OR v.total_devuelto<>0 THEN RAISE EXCEPTION 'Para cerrar se requieren detalles y cobro completo sin devolucion'; END IF;
 ELSIF NEW.estado_cuenta='CANCELADA' THEN
 PERFORM fn_exigir_permiso(NEW.usuario_cancelo_id,NEW.sucursal_id,'CANCELAR_ORDEN');
 IF v.cobro_retenido<>0 THEN RAISE EXCEPTION 'Devolver los pagos antes de cancelar'; END IF;
 ELSE RAISE EXCEPTION 'No reabrir una cuenta cerrada'; END IF;
 END IF;
 IF NEW.estado_comanda<>OLD.estado_comanda AND NOT (
 (OLD.estado_comanda='PENDIENTE' AND NEW.estado_comanda IN ('EN_PREPARACION','CANCELADO')) OR
 (OLD.estado_comanda='EN_PREPARACION' AND NEW.estado_comanda IN ('LISTO_PARA_ENTREGA','CANCELADO')) OR
 (OLD.estado_comanda='LISTO_PARA_ENTREGA' AND NEW.estado_comanda IN ('ENTREGADO','CANCELADO')) OR
 (OLD.estado_comanda='ENTREGADO' AND NEW.estado_comanda='CANCELADO')) THEN RAISE EXCEPTION 'Transicion de preparacion invalida'; END IF;
 IF NEW.estado_comanda='ENTREGADO' AND OLD.estado_comanda<>'ENTREGADO' THEN
 IF EXISTS(SELECT 1 FROM orden_detalles d WHERE d.orden_id=NEW.id AND NOT EXISTS
 (SELECT 1 FROM orden_consumos c WHERE c.orden_detalle_id=d.id) AND NOT EXISTS(SELECT 1 FROM orden_control_inventario ci WHERE ci.detalle_id=d.id)) THEN RAISE EXCEPTION 'Registrar consumos antes de entregar'; END IF;
 NEW.fecha_despachado=coalesce(NEW.fecha_despachado,clock_timestamp()); END IF;
 NEW.version=OLD.version+1; NEW.updated_at=clock_timestamp(); RETURN NEW;
END $$;
CREATE OR REPLACE FUNCTION fn_correccion_compra() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE d v_compra_lineas_saldo%ROWTYPE;v inventario_sucursal%ROWTYPE;e text;nuevo numeric; BEGIN
 PERFORM fn_exigir_permiso(NEW.usuario_id,NEW.sucursal_id,'RECIBIR_COMPRA');
 PERFORM fn_exigir_permiso(NEW.usuario_id,NEW.sucursal_id,'AJUSTAR_INVENTARIO');
 PERFORM fn_exigir_permiso(NEW.usuario_id,NEW.sucursal_id,'VER_COSTOS_REALES');
 SELECT estado INTO STRICT e FROM compras WHERE id=NEW.compra_id AND sucursal_id=NEW.sucursal_id FOR UPDATE;
 IF e<>'RECIBIDA' THEN RAISE EXCEPTION 'Solo se corrigen compras recibidas'; END IF;
 SELECT * INTO STRICT d FROM v_compra_lineas_saldo WHERE id=NEW.detalle_id;
 IF (d.compra_id,d.sucursal_id,d.insumo_id) IS DISTINCT FROM (NEW.compra_id,NEW.sucursal_id,NEW.insumo_id) THEN RAISE EXCEPTION 'La linea no pertenece a esta compra'; END IF;
 IF d.cantidad_restante<=0 THEN RAISE EXCEPTION 'Esta linea ya fue devuelta por completo'; END IF;
 IF NOT (SELECT afecta_inventario FROM compra_detalles WHERE id=d.id) THEN
  IF NEW.tipo='DEVOLUCION' THEN
   IF NEW.cantidad>d.cantidad_restante THEN RAISE EXCEPTION 'La devolucion supera la compra disponible'; END IF;
   NEW.variacion_documento=-least(d.total_vigente,CASE WHEN NEW.cantidad=d.cantidad_restante THEN d.total_vigente ELSE round(d.referencia_vigente*NEW.cantidad/d.cantidad_base,2) END);
  ELSE
   IF NEW.cantidad_en_stock<>0 THEN RAISE EXCEPTION 'Esta compra no incorporo inventario; indica cero unidades en stock';END IF;
   NEW.variacion_documento=round(NEW.importe_referencia*d.cantidad_restante/d.cantidad_base,2)-d.total_vigente;
   IF NEW.variacion_documento=0 THEN RAISE EXCEPTION 'El importe ya coincide';END IF;
  END IF;
  NEW.variacion_inventario=0;NEW.impacto_resultado=NEW.variacion_documento;NEW.costo_confirmado=true;RETURN NEW;
 END IF;
 INSERT INTO inventario_sucursal(sucursal_id,insumo_id) VALUES(NEW.sucursal_id,NEW.insumo_id) ON CONFLICT DO NOTHING;
 SELECT * INTO STRICT v FROM inventario_sucursal WHERE sucursal_id=NEW.sucursal_id AND insumo_id=NEW.insumo_id FOR UPDATE;
 IF NEW.tipo='DEVOLUCION' THEN
  IF NEW.cantidad>d.cantidad_restante OR NEW.cantidad>v.stock_actual THEN RAISE EXCEPTION 'La devolucion supera la compra disponible o el stock actual'; END IF;
  NEW.variacion_documento=-least(d.total_vigente,CASE WHEN NEW.cantidad=d.cantidad_restante THEN d.total_vigente ELSE round(d.referencia_vigente*NEW.cantidad/d.cantidad_base,2) END);
  NEW.variacion_inventario=-round(NEW.cantidad*v.costo_unitario_promedio,6);
  NEW.costo_confirmado=coalesce(v.costo_confirmado,v.costo_unitario_promedio>0);
 ELSE
  IF NEW.cantidad_en_stock>least(v.stock_actual,d.cantidad_restante) THEN RAISE EXCEPTION 'Revisa cuantas unidades de esta compra siguen en stock'; END IF;
  nuevo=round(NEW.importe_referencia*d.cantidad_restante/d.cantidad_base,2);
  NEW.variacion_documento=nuevo-d.total_vigente;
  IF NEW.variacion_documento=0 THEN RAISE EXCEPTION 'El importe ya coincide con el vigente'; END IF;
  NEW.variacion_inventario=round(NEW.variacion_documento*NEW.cantidad_en_stock/d.cantidad_restante,6);
  IF round(v.stock_actual*v.costo_unitario_promedio+NEW.variacion_inventario,6)<0 THEN RAISE EXCEPTION 'Esta correccion dejaria una valoracion negativa; verifica costo y unidades restantes'; END IF;
  NEW.costo_confirmado=true;
 END IF;
 NEW.impacto_resultado=NEW.variacion_documento-NEW.variacion_inventario;
 RETURN NEW;
END $$;
CREATE OR REPLACE FUNCTION fn_aplicar_correccion_compra() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF NOT (SELECT afecta_inventario FROM compra_detalles WHERE id=NEW.detalle_id) THEN RETURN NULL; END IF;
 IF NEW.tipo='DEVOLUCION' THEN
  INSERT INTO movimientos_inventario(sucursal_id,insumo_id,usuario_id,tipo_movimiento,cantidad,costo_unitario_aplicado,correccion_compra_id,motivo,clave_idempotencia)
  VALUES(NEW.sucursal_id,NEW.insumo_id,NEW.usuario_id,'DEVOLUCION_COMPRA',NEW.cantidad,0,NEW.id,NEW.motivo,NEW.clave_operacion);
 ELSE
  UPDATE inventario_sucursal SET costo_unitario_promedio=CASE WHEN stock_actual=0 THEN costo_unitario_promedio ELSE
  round((stock_actual*costo_unitario_promedio+NEW.variacion_inventario)/stock_actual,6) END,updated_at=clock_timestamp()
  WHERE sucursal_id=NEW.sucursal_id AND insumo_id=NEW.insumo_id;
 END IF;RETURN NULL;
END $$;
-- Los gastos pagados al crearlos no tenían instante de pago propio.
-- No se inventan fechas para datos anteriores: el fallback conserva su fecha conocida.
ALTER TABLE gastos_operativos ADD COLUMN pagado_en timestamptz;
CREATE FUNCTION fn_fecha_pago_gasto() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 NEW.pagado_en=CASE WHEN NEW.medio_desembolso IN ('CAJA','BANCO') THEN clock_timestamp() ELSE NULL END;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_fecha_pago BEFORE INSERT ON gastos_operativos FOR EACH ROW EXECUTE FUNCTION fn_fecha_pago_gasto();
-- Un hecho monetario por documento: no sumar de nuevo movimientos de caja o tesoreria.
CREATE VIEW v_flujo_dinero AS
 SELECT sucursal_id,created_at fecha,'VENTAS'::text clase,monto_pagado importe FROM orden_pagos
 UNION ALL SELECT sucursal_id,created_at,'VENTAS',-monto FROM devoluciones_pago
 UNION ALL SELECT sucursal_id,created_at,CASE WHEN compra_id IS NOT NULL THEN 'COMPRAS' ELSE 'GASTOS' END,monto FROM pagos_administrativos
 UNION ALL SELECT r.sucursal_id,r.created_at,CASE WHEN p.compra_id IS NOT NULL THEN 'COMPRAS' ELSE 'GASTOS' END,-r.monto FROM reversiones_pago_administrativo r JOIN pagos_administrativos p ON p.id=r.pago_id
 UNION ALL SELECT sucursal_id,created_at,'COMPRAS',-monto FROM reintegros_proveedor
 UNION ALL SELECT g.sucursal_id,coalesce(g.pagado_en,(SELECT min(m.created_at) FROM movimientos_caja m WHERE m.gasto_id=g.id),g.fecha_devengo::timestamp AT TIME ZONE 'America/La_Paz'),'GASTOS',g.monto FROM gastos_operativos g WHERE g.medio_desembolso IN ('CAJA','BANCO')
 UNION ALL SELECT sucursal_id,created_at,'GASTOS',-monto_recuperado FROM reversiones_gasto
 UNION ALL SELECT m.sucursal_id,m.created_at,CASE m.tipo WHEN 'EGRESO_ADELANTO' THEN 'ADELANTOS' WHEN 'RETIRO_PROPIETARIO' THEN 'RETIROS' ELSE 'APORTES' END,m.monto
 FROM movimientos_caja m WHERE m.tipo IN ('EGRESO_ADELANTO','RETIRO_PROPIETARIO','INGRESO_EXTRA')
 AND NOT EXISTS(SELECT 1 FROM reversiones_pago_administrativo r WHERE r.movimiento_caja_id=m.id)
 AND NOT EXISTS(SELECT 1 FROM reintegros_proveedor r WHERE r.movimiento_caja_id=m.id)
 AND NOT EXISTS(SELECT 1 FROM reversiones_gasto r WHERE r.movimiento_caja_id=m.id);
