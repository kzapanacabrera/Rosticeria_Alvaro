-- Correcciones append-only: el comprobante recibido y sus pagos permanecen intactos.
CREATE TABLE correcciones_compra (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 compra_id bigint NOT NULL,sucursal_id bigint NOT NULL,usuario_id bigint NOT NULL,
 detalle_id bigint NOT NULL,insumo_id bigint NOT NULL,
 tipo varchar(15) NOT NULL CHECK(tipo IN ('DEVOLUCION','PRECIO')),
 cantidad numeric(16,6) NOT NULL CHECK(cantidad>=0),
 importe_referencia numeric(12,2),cantidad_en_stock numeric(16,6) NOT NULL DEFAULT 0 CHECK(cantidad_en_stock>=0),
 variacion_documento numeric(12,2) NOT NULL DEFAULT 0,
 variacion_inventario numeric(16,6) NOT NULL DEFAULT 0,
 impacto_resultado numeric(16,6) NOT NULL DEFAULT 0,costo_confirmado boolean NOT NULL DEFAULT false,
 motivo text NOT NULL CHECK(length(trim(motivo))>0),referencia varchar(250),
 clave_operacion uuid NOT NULL UNIQUE,created_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(id,sucursal_id,insumo_id),
 FOREIGN KEY(compra_id,sucursal_id) REFERENCES compras(id,sucursal_id),
 FOREIGN KEY(detalle_id,sucursal_id,insumo_id) REFERENCES compra_detalles(id,sucursal_id,insumo_id),
 FOREIGN KEY(usuario_id,sucursal_id) REFERENCES usuario_sucursales(usuario_id,sucursal_id),
 CHECK((tipo='DEVOLUCION' AND cantidad>0 AND importe_referencia IS NULL AND cantidad_en_stock=0)
 OR (tipo='PRECIO' AND cantidad=0 AND importe_referencia IS NOT NULL AND importe_referencia>=0))
);
CREATE INDEX ix_correcciones_detalle ON correcciones_compra(detalle_id,id);
CREATE INDEX ix_correcciones_local_fecha ON correcciones_compra(sucursal_id,created_at);
CREATE TABLE reversiones_pago_administrativo (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,pago_id bigint NOT NULL UNIQUE REFERENCES pagos_administrativos(id),
 sucursal_id bigint NOT NULL,usuario_id bigint NOT NULL,
 monto numeric(12,2) NOT NULL CHECK(monto>0),
 medio varchar(10) NOT NULL CHECK(medio IN ('CAJA','BANCO','REGISTRO')),
 motivo text NOT NULL CHECK(length(trim(motivo))>0),referencia varchar(250),
 movimiento_caja_id bigint UNIQUE REFERENCES movimientos_caja(id),clave uuid NOT NULL UNIQUE,
 created_at timestamptz NOT NULL DEFAULT now(),
 FOREIGN KEY(usuario_id,sucursal_id) REFERENCES usuario_sucursales(usuario_id,sucursal_id),
 CHECK((medio='CAJA')=(movimiento_caja_id IS NOT NULL)),
 CHECK(medio='CAJA' OR nullif(trim(referencia),'') IS NOT NULL)
);
CREATE TABLE reintegros_proveedor (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,compra_id bigint NOT NULL,sucursal_id bigint NOT NULL,usuario_id bigint NOT NULL,
 monto numeric(12,2) NOT NULL CHECK(monto>0),
 medio varchar(10) NOT NULL CHECK(medio IN ('CAJA','BANCO','REGISTRO')),
 motivo text NOT NULL CHECK(length(trim(motivo))>0),referencia varchar(250),
 movimiento_caja_id bigint UNIQUE REFERENCES movimientos_caja(id),clave uuid NOT NULL UNIQUE,
 created_at timestamptz NOT NULL DEFAULT now(),
 FOREIGN KEY(compra_id,sucursal_id) REFERENCES compras(id,sucursal_id),
 FOREIGN KEY(usuario_id,sucursal_id) REFERENCES usuario_sucursales(usuario_id,sucursal_id),
 CHECK((medio='CAJA')=(movimiento_caja_id IS NOT NULL)),
 CHECK(medio='CAJA' OR nullif(trim(referencia),'') IS NOT NULL)
);
CREATE INDEX ix_reintegros_compra ON reintegros_proveedor(compra_id);
CREATE VIEW v_pagos_administrativos_vigentes AS
 SELECT p.* FROM pagos_administrativos p WHERE NOT EXISTS(SELECT 1 FROM reversiones_pago_administrativo r WHERE r.pago_id=p.id);
CREATE VIEW v_compra_lineas_saldo AS
 SELECT d.*,d.cantidad_base-coalesce(c.devueltas,0) cantidad_restante,
 d.total_linea+coalesce(c.variacion,0) total_vigente,
 coalesce((SELECT importe_referencia FROM correcciones_compra WHERE detalle_id=d.id AND tipo='PRECIO' ORDER BY id DESC LIMIT 1),d.total_linea) referencia_vigente
 FROM compra_detalles d LEFT JOIN LATERAL(SELECT sum(cantidad) FILTER(WHERE tipo='DEVOLUCION') devueltas,sum(variacion_documento) variacion FROM correcciones_compra WHERE detalle_id=d.id) c ON true;
CREATE VIEW v_saldos_compra AS
 SELECT c.id,c.sucursal_id,coalesce(d.original,0) total_original,coalesce(d.vigente,0) total_vigente,
 coalesce(p.pagado,0)-coalesce(r.reintegrado,0) pagado,
 greatest(coalesce(d.vigente,0)-coalesce(p.pagado,0)+coalesce(r.reintegrado,0),0) pendiente,
 greatest(coalesce(p.pagado,0)-coalesce(r.reintegrado,0)-coalesce(d.vigente,0),0) credito
 FROM compras c LEFT JOIN LATERAL(SELECT sum(total_linea) original,sum(total_vigente) vigente FROM v_compra_lineas_saldo WHERE compra_id=c.id) d ON true
 LEFT JOIN LATERAL(SELECT sum(monto) pagado FROM v_pagos_administrativos_vigentes WHERE compra_id=c.id) p ON true
 LEFT JOIN LATERAL(SELECT sum(monto) reintegrado FROM reintegros_proveedor WHERE compra_id=c.id) r ON true;

ALTER TABLE movimientos_inventario ADD COLUMN correccion_compra_id bigint UNIQUE;
ALTER TABLE movimientos_inventario ADD FOREIGN KEY(correccion_compra_id,sucursal_id,insumo_id) REFERENCES correcciones_compra(id,sucursal_id,insumo_id);
ALTER TABLE movimientos_inventario DROP CONSTRAINT movimientos_inventario_tipo_movimiento_check;
ALTER TABLE movimientos_inventario ADD CONSTRAINT movimientos_inventario_tipo_movimiento_check CHECK(tipo_movimiento IN
 ('APERTURA','COMPRA_PROVEEDOR','CONSUMO_PRODUCCION','SALIDA_PRODUCCION','CONSUMO_VENTA_RECETA','MERMA','AJUSTE_POSITIVO','AJUSTE_NEGATIVO','DEVOLUCION_COMPRA'));
DO $$ DECLARE v_name text; BEGIN
 SELECT conname INTO STRICT v_name FROM pg_constraint WHERE conrelid='movimientos_inventario'::regclass AND contype='c' AND pg_get_constraintdef(oid) LIKE '%num_nonnulls%';
 EXECUTE format('ALTER TABLE movimientos_inventario DROP CONSTRAINT %I',v_name);
END $$;
ALTER TABLE movimientos_inventario ADD CHECK(num_nonnulls(compra_detalle_id,tanda_consumo_id,tanda_salida_id,orden_consumo_id,merma_id,correccion_compra_id)=
 CASE WHEN tipo_movimiento IN ('APERTURA','AJUSTE_POSITIVO','AJUSTE_NEGATIVO') THEN 0 ELSE 1 END);
ALTER TABLE movimientos_inventario ADD CHECK((tipo_movimiento='DEVOLUCION_COMPRA')=(correccion_compra_id IS NOT NULL));

CREATE FUNCTION fn_correccion_compra() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE d v_compra_lineas_saldo%ROWTYPE;v inventario_sucursal%ROWTYPE;e text;nuevo numeric; BEGIN
 PERFORM fn_exigir_permiso(NEW.usuario_id,NEW.sucursal_id,'RECIBIR_COMPRA');
 PERFORM fn_exigir_permiso(NEW.usuario_id,NEW.sucursal_id,'AJUSTAR_INVENTARIO');
 PERFORM fn_exigir_permiso(NEW.usuario_id,NEW.sucursal_id,'VER_COSTOS_REALES');
 SELECT estado INTO STRICT e FROM compras WHERE id=NEW.compra_id AND sucursal_id=NEW.sucursal_id FOR UPDATE;
 IF e<>'RECIBIDA' THEN RAISE EXCEPTION 'Solo se corrigen compras recibidas'; END IF;
 SELECT * INTO STRICT d FROM v_compra_lineas_saldo WHERE id=NEW.detalle_id;
 IF (d.compra_id,d.sucursal_id,d.insumo_id) IS DISTINCT FROM (NEW.compra_id,NEW.sucursal_id,NEW.insumo_id) THEN RAISE EXCEPTION 'La linea no pertenece a esta compra'; END IF;
 IF d.cantidad_restante<=0 THEN RAISE EXCEPTION 'Esta linea ya fue devuelta por completo'; END IF;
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
CREATE TRIGGER trg_validar BEFORE INSERT ON correcciones_compra FOR EACH ROW EXECUTE FUNCTION fn_correccion_compra();
CREATE FUNCTION fn_aplicar_correccion_compra() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF NEW.tipo='DEVOLUCION' THEN
  INSERT INTO movimientos_inventario(sucursal_id,insumo_id,usuario_id,tipo_movimiento,cantidad,costo_unitario_aplicado,correccion_compra_id,motivo,clave_idempotencia)
  VALUES(NEW.sucursal_id,NEW.insumo_id,NEW.usuario_id,'DEVOLUCION_COMPRA',NEW.cantidad,0,NEW.id,NEW.motivo,NEW.clave_operacion);
 ELSE
  UPDATE inventario_sucursal SET costo_unitario_promedio=CASE WHEN stock_actual=0 THEN costo_unitario_promedio ELSE
  round((stock_actual*costo_unitario_promedio+NEW.variacion_inventario)/stock_actual,6) END,updated_at=clock_timestamp()
  WHERE sucursal_id=NEW.sucursal_id AND insumo_id=NEW.insumo_id;
 END IF;RETURN NULL;
END $$;
CREATE TRIGGER trg_aplicar AFTER INSERT ON correcciones_compra FOR EACH ROW EXECUTE FUNCTION fn_aplicar_correccion_compra();

CREATE FUNCTION fn_revertir_pago_administrativo() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE p pagos_administrativos%ROWTYPE;m movimientos_caja%ROWTYPE;s v_saldos_compra%ROWTYPE; BEGIN
 PERFORM fn_exigir_permiso(NEW.usuario_id,NEW.sucursal_id,'AUTORIZAR_RETIRO');
 SELECT * INTO STRICT p FROM pagos_administrativos WHERE id=NEW.pago_id AND sucursal_id=NEW.sucursal_id;
 IF p.compra_id IS NOT NULL THEN
  PERFORM 1 FROM compras WHERE id=p.compra_id FOR UPDATE;
  SELECT * INTO STRICT s FROM v_saldos_compra WHERE id=p.compra_id;
  IF s.pagado<p.monto THEN RAISE EXCEPTION 'El pago tiene reintegros posteriores: no puede anularse dos veces ese dinero'; END IF;
 ELSE
  PERFORM 1 FROM gastos_operativos WHERE id=p.gasto_id FOR UPDATE;
  IF EXISTS(SELECT 1 FROM reversiones_gasto WHERE gasto_id=p.gasto_id) THEN RAISE EXCEPTION 'El gasto ya fue anulado y recuperado'; END IF;
 END IF;
 IF NEW.medio='REGISTRO' AND p.medio='CAJA' AND EXISTS(SELECT 1 FROM movimientos_caja original JOIN turnos_caja turno ON turno.id=original.turno_caja_id WHERE original.id=p.movimiento_caja_id AND turno.estado='ABIERTO') THEN
 RAISE EXCEPTION 'El pago pertenece a la caja abierta: corregir tambien su efectivo o registrar una recuperacion externa real'; END IF;
 NEW.monto=p.monto;
 IF NEW.medio='CAJA' THEN
  SELECT * INTO STRICT m FROM movimientos_caja WHERE id=NEW.movimiento_caja_id;
  IF (m.sucursal_id,m.usuario_id,m.tipo,m.monto,m.clave_idempotencia) IS DISTINCT FROM
  (NEW.sucursal_id,NEW.usuario_id,'INGRESO_EXTRA'::varchar,NEW.monto,NEW.clave) THEN RAISE EXCEPTION 'La recuperacion de caja no coincide'; END IF;
 END IF; RETURN NEW;
END $$;
CREATE TRIGGER trg_validar BEFORE INSERT ON reversiones_pago_administrativo FOR EACH ROW EXECUTE FUNCTION fn_revertir_pago_administrativo();
CREATE FUNCTION fn_reintegro_proveedor() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE s v_saldos_compra%ROWTYPE;m movimientos_caja%ROWTYPE; BEGIN
 PERFORM fn_exigir_permiso(NEW.usuario_id,NEW.sucursal_id,'AUTORIZAR_RETIRO');
 PERFORM 1 FROM compras WHERE id=NEW.compra_id AND sucursal_id=NEW.sucursal_id FOR UPDATE;
 IF NOT FOUND THEN RAISE EXCEPTION 'Compra de otro local'; END IF;
 SELECT * INTO STRICT s FROM v_saldos_compra WHERE id=NEW.compra_id;
 IF NEW.monto>s.credito THEN RAISE EXCEPTION 'El reintegro supera el saldo a favor'; END IF;
 IF NEW.medio='CAJA' THEN
  SELECT * INTO STRICT m FROM movimientos_caja WHERE id=NEW.movimiento_caja_id;
  IF (m.sucursal_id,m.usuario_id,m.tipo,m.monto,m.clave_idempotencia) IS DISTINCT FROM
  (NEW.sucursal_id,NEW.usuario_id,'INGRESO_EXTRA'::varchar,NEW.monto,NEW.clave) THEN RAISE EXCEPTION 'El reintegro de caja no coincide'; END IF;
 END IF;RETURN NEW;
END $$;
CREATE TRIGGER trg_validar BEFORE INSERT ON reintegros_proveedor FOR EACH ROW EXECUTE FUNCTION fn_reintegro_proveedor();

CREATE OR REPLACE FUNCTION fn_pago_administrativo() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_total numeric;v_pagado numeric;v_estado text;m movimientos_caja%ROWTYPE; BEGIN
 PERFORM fn_exigir_permiso(NEW.usuario_id,NEW.sucursal_id,'AUTORIZAR_RETIRO');
 IF NEW.compra_id IS NOT NULL THEN
  SELECT estado INTO STRICT v_estado FROM compras WHERE id=NEW.compra_id AND sucursal_id=NEW.sucursal_id FOR UPDATE;
  IF v_estado<>'RECIBIDA' THEN RAISE EXCEPTION 'Solo se pagan compras recibidas'; END IF;
  SELECT total_vigente,pagado INTO STRICT v_total,v_pagado FROM v_saldos_compra WHERE id=NEW.compra_id;
 ELSE
  SELECT medio_desembolso,monto INTO STRICT v_estado,v_total FROM gastos_operativos WHERE id=NEW.gasto_id AND sucursal_id=NEW.sucursal_id FOR UPDATE;
  IF v_estado<>'PENDIENTE' THEN RAISE EXCEPTION 'Este gasto ya se registro pagado'; END IF;
  SELECT coalesce(sum(monto),0) INTO v_pagado FROM v_pagos_administrativos_vigentes WHERE gasto_id=NEW.gasto_id;
 END IF;
 IF v_pagado+NEW.monto>v_total THEN RAISE EXCEPTION 'El pago supera el saldo pendiente'; END IF;
 IF NEW.medio='CAJA' THEN
  SELECT * INTO STRICT m FROM movimientos_caja WHERE id=NEW.movimiento_caja_id;
  IF m.sucursal_id<>NEW.sucursal_id OR m.usuario_id<>NEW.usuario_id OR m.monto<>NEW.monto
   OR m.tipo<>(CASE WHEN NEW.compra_id IS NOT NULL THEN 'PAGO_PROVEEDOR' ELSE 'EGRESO_GASTO_MENOR' END)
   OR m.gasto_id IS NOT NULL OR m.clave_idempotencia<>NEW.clave THEN RAISE EXCEPTION 'Pago y salida de caja no coinciden'; END IF;
 END IF;RETURN NEW;
END $$;
DO $$ DECLARE t text; BEGIN
 FOREACH t IN ARRAY ARRAY['correcciones_compra','reversiones_pago_administrativo','reintegros_proveedor'] LOOP
 EXECUTE format('CREATE TRIGGER trg_inmutable BEFORE UPDATE OR DELETE ON %I FOR EACH ROW EXECUTE FUNCTION fn_inmutable()',t);
 EXECUTE format('CREATE TRIGGER trg_auditoria AFTER INSERT ON %I FOR EACH ROW EXECUTE FUNCTION fn_auditar()',t);
 END LOOP;
END $$;

CREATE OR REPLACE FUNCTION fn_reversion_gasto() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE g gastos_operativos%ROWTYPE; v_pagado numeric; m movimientos_caja%ROWTYPE;
BEGIN
 PERFORM fn_exigir_permiso(NEW.usuario_id,NEW.sucursal_id,'AUTORIZAR_RETIRO');
 SELECT * INTO STRICT g FROM gastos_operativos WHERE id=NEW.gasto_id AND sucursal_id=NEW.sucursal_id FOR UPDATE;
 SELECT CASE WHEN g.medio_desembolso='PENDIENTE' THEN coalesce(sum(monto),0) ELSE g.monto END
 INTO v_pagado FROM v_pagos_administrativos_vigentes WHERE gasto_id=g.id;
 IF NEW.monto_recuperado<>v_pagado THEN RAISE EXCEPTION 'Debe recuperar el importe pagado antes de anular'; END IF;
 IF NEW.medio='CAJA' THEN
  SELECT * INTO STRICT m FROM movimientos_caja WHERE id=NEW.movimiento_caja_id;
  IF m.sucursal_id<>NEW.sucursal_id OR m.usuario_id<>NEW.usuario_id OR m.tipo<>'INGRESO_EXTRA'
    OR m.monto<>NEW.monto_recuperado OR m.clave_idempotencia<>NEW.clave THEN RAISE EXCEPTION 'Recuperacion y entrada de caja no coinciden'; END IF;
 END IF;
 RETURN NEW;
END $$;

ALTER TABLE confirmaciones_costo DROP CONSTRAINT confirmaciones_costo_tipo_check;
ALTER TABLE confirmaciones_costo ADD CONSTRAINT confirmaciones_costo_tipo_check CHECK(tipo IN ('STOCK','VENTA','MERMA','AJUSTE','PRODUCCION','COMPRA'));
CREATE VIEW v_correcciones_compra_costeadas AS SELECT c.*,
 CASE WHEN x.id IS NULL THEN c.impacto_resultado ELSE c.variacion_documento+round(c.cantidad*x.costo_unitario,6) END impacto_efectivo,
 (x.id IS NOT NULL OR c.costo_confirmado) conocido FROM correcciones_compra c
 LEFT JOIN confirmaciones_costo x ON x.tipo='COMPRA' AND x.referencia_id=c.id;
CREATE OR REPLACE FUNCTION fn_confirmar_costo() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_cantidad numeric;v_costo numeric;v_conocido boolean;v_insumo bigint;v_local bigint; BEGIN
 PERFORM fn_exigir_permiso(NEW.usuario_id,NEW.sucursal_id,'AJUSTAR_INVENTARIO');
 PERFORM fn_exigir_permiso(NEW.usuario_id,NEW.sucursal_id,'VER_COSTOS_REALES');
 IF NEW.tipo='STOCK' THEN
  SELECT stock_actual,costo_unitario_promedio,coalesce(costo_confirmado,costo_unitario_promedio>0),insumo_id,sucursal_id
  INTO v_cantidad,v_costo,v_conocido,v_insumo,v_local FROM inventario_sucursal
  WHERE sucursal_id=NEW.sucursal_id AND insumo_id=NEW.referencia_id FOR UPDATE;
 ELSIF NEW.tipo='VENTA' THEN
  SELECT cantidad,costo_unitario_aplicado,coalesce(costo_confirmado,costo_unitario_aplicado>0),insumo_id,sucursal_id
  INTO v_cantidad,v_costo,v_conocido,v_insumo,v_local FROM orden_consumos WHERE id=NEW.referencia_id FOR UPDATE;
 ELSIF NEW.tipo='MERMA' THEN
  SELECT cantidad,costo_unitario,coalesce(costo_confirmado,costo_unitario>0),insumo_id,sucursal_id
  INTO v_cantidad,v_costo,v_conocido,v_insumo,v_local FROM registro_mermas
  WHERE id=NEW.referencia_id AND tratamiento_stock='DESCONTAR' FOR UPDATE;
 ELSIF NEW.tipo='PRODUCCION' THEN
  SELECT cantidad,costo_unitario,costo_confirmado,insumo_id,sucursal_id
  INTO v_cantidad,v_costo,v_conocido,v_insumo,v_local FROM perdidas_produccion_detalles WHERE id=NEW.referencia_id FOR UPDATE;
 ELSIF NEW.tipo='COMPRA' THEN
  SELECT cantidad,CASE WHEN cantidad=0 THEN 0 ELSE -variacion_inventario/cantidad END,costo_confirmado,insumo_id,sucursal_id
  INTO v_cantidad,v_costo,v_conocido,v_insumo,v_local FROM correcciones_compra WHERE id=NEW.referencia_id AND tipo='DEVOLUCION' FOR UPDATE;
 ELSE
  SELECT cantidad,costo_unitario_aplicado,coalesce(costo_confirmado,costo_unitario_aplicado>0),insumo_id,sucursal_id
  INTO v_cantidad,v_costo,v_conocido,v_insumo,v_local FROM movimientos_inventario
  WHERE id=NEW.referencia_id AND tipo_movimiento='AJUSTE_NEGATIVO' FOR UPDATE;
 END IF;
 IF v_local IS DISTINCT FROM NEW.sucursal_id OR v_insumo IS DISTINCT FROM NEW.insumo_id
 OR v_cantidad<=0 OR v_conocido THEN RAISE EXCEPTION 'El costo no esta pendiente en este local'; END IF;
 NEW.cantidad=v_cantidad;NEW.costo_anterior=v_costo;RETURN NEW;
END $$;
