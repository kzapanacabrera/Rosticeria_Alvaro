-- Un cero sin confirmacion no acredita que el insumo fuera gratuito.
ALTER TABLE inventario_sucursal ADD COLUMN costo_confirmado boolean;
ALTER TABLE movimientos_inventario ADD COLUMN costo_confirmado boolean;
ALTER TABLE orden_consumos ADD COLUMN costo_confirmado boolean;
ALTER TABLE tanda_consumos ADD COLUMN costo_confirmado boolean;
ALTER TABLE registro_mermas ADD COLUMN costo_confirmado boolean;

-- Backfill exclusivo de metadatos. No cambia cantidades, importes ni documentos.
-- La excepcion desaparece dentro de esta misma migracion.
CREATE OR REPLACE FUNCTION fn_inmutable() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF TG_OP='UPDATE' AND OLD.costo_confirmado IS NULL AND NEW.costo_confirmado IS NOT NULL
 -- PostgreSQL calcula las columnas generadas despues de los BEFORE triggers:
 -- NEW contiene NULL en esos derivados. Sus operandos si deben permanecer iguales.
 AND TG_TABLE_NAME IN ('movimientos_inventario','orden_consumos','registro_mermas')
 AND (to_jsonb(NEW)-ARRAY['costo_confirmado','costo_total','costo_total_perdida'])=
     (to_jsonb(OLD)-ARRAY['costo_confirmado','costo_total','costo_total_perdida']) THEN RETURN NEW; END IF;
 RAISE EXCEPTION '% es un registro historico: no admite %; registre una operacion compensatoria',TG_TABLE_NAME,TG_OP;
END $$;
-- Todo insumo que recibio una entrada no valorada se trata conservadoramente
-- como pendiente, incluidos sus elaborados. Una confirmacion posterior aporta evidencia.
CREATE TEMP TABLE costos_pendientes_v112 ON COMMIT DROP AS
WITH RECURSIVE p(sucursal_id,insumo_id) AS (
 SELECT sucursal_id,insumo_id FROM movimientos_inventario
 WHERE tipo_movimiento IN ('APERTURA','AJUSTE_POSITIVO') AND costo_unitario_aplicado=0
 UNION
 SELECT t.sucursal_id,t.insumo_pollo_cocido_id FROM tandas_spiedo t
 JOIN tanda_consumos c ON c.tanda_id=t.id JOIN p ON p.sucursal_id=c.sucursal_id AND p.insumo_id=c.insumo_id
) SELECT * FROM p;
UPDATE movimientos_inventario m SET costo_confirmado=
 CASE WHEN tipo_movimiento='COMPRA_PROVEEDOR' THEN true
 ELSE costo_unitario_aplicado>0 AND NOT EXISTS(SELECT 1 FROM costos_pendientes_v112 p WHERE (p.sucursal_id,p.insumo_id)=(m.sucursal_id,m.insumo_id)) END;
UPDATE orden_consumos c SET costo_confirmado=costo_unitario_aplicado>0
 AND NOT EXISTS(SELECT 1 FROM costos_pendientes_v112 p WHERE (p.sucursal_id,p.insumo_id)=(c.sucursal_id,c.insumo_id));
UPDATE registro_mermas c SET costo_confirmado=costo_unitario>0
 AND NOT EXISTS(SELECT 1 FROM costos_pendientes_v112 p WHERE (p.sucursal_id,p.insumo_id)=(c.sucursal_id,c.insumo_id));
UPDATE inventario_sucursal c SET costo_confirmado=costo_unitario_promedio>0
 AND NOT EXISTS(SELECT 1 FROM costos_pendientes_v112 p WHERE (p.sucursal_id,p.insumo_id)=(c.sucursal_id,c.insumo_id));
CREATE OR REPLACE FUNCTION fn_inmutable() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 RAISE EXCEPTION '% es un registro historico: no admite %; registre una operacion compensatoria',TG_TABLE_NAME,TG_OP;
END $$;

CREATE TABLE confirmaciones_costo (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 sucursal_id bigint NOT NULL REFERENCES sucursales(id), usuario_id bigint NOT NULL,
 insumo_id bigint NOT NULL REFERENCES insumos(id),
 tipo varchar(20) NOT NULL CHECK(tipo IN ('STOCK','VENTA','MERMA','AJUSTE')),
 referencia_id bigint NOT NULL,
 cantidad numeric(16,6) NOT NULL CHECK(cantidad>0),
 costo_anterior numeric(16,6) NOT NULL CHECK(costo_anterior>=0),
 costo_unitario numeric(16,6) NOT NULL CHECK(costo_unitario>=0),
 motivo text NOT NULL CHECK(length(trim(motivo))>0),
 clave_operacion uuid NOT NULL UNIQUE,created_at timestamptz NOT NULL DEFAULT now(),
 FOREIGN KEY(usuario_id,sucursal_id) REFERENCES usuario_sucursales(usuario_id,sucursal_id)
);
CREATE UNIQUE INDEX uq_confirmacion_historica ON confirmaciones_costo(tipo,referencia_id) WHERE tipo<>'STOCK';
CREATE INDEX ix_confirmacion_local ON confirmaciones_costo(sucursal_id,created_at);
CREATE TRIGGER trg_inmutable BEFORE UPDATE OR DELETE ON confirmaciones_costo FOR EACH ROW EXECUTE FUNCTION fn_inmutable();
CREATE TRIGGER trg_auditar AFTER INSERT ON confirmaciones_costo FOR EACH ROW EXECUTE FUNCTION fn_auditar();

CREATE OR REPLACE FUNCTION fn_proteger_saldo() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF TG_OP='INSERT' AND (NEW.stock_actual<>0 OR NEW.costo_unitario_promedio<>0 OR NEW.costo_confirmado IS TRUE) THEN
 RAISE EXCEPTION 'Crear existencias en cero y registrar APERTURA en movimientos_inventario'; END IF;
 IF TG_OP='UPDATE' AND pg_trigger_depth()<2 AND
 (NEW.stock_actual,NEW.costo_unitario_promedio,NEW.costo_confirmado) IS DISTINCT FROM
 (OLD.stock_actual,OLD.costo_unitario_promedio,OLD.costo_confirmado) THEN
 RAISE EXCEPTION 'No editar saldos: registrar un movimiento o una confirmacion de costo'; END IF;
 RETURN NEW;
END $$;

CREATE FUNCTION fn_confirmar_costo() RETURNS trigger LANGUAGE plpgsql AS $$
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
 ELSE
  SELECT cantidad,costo_unitario_aplicado,coalesce(costo_confirmado,costo_unitario_aplicado>0),insumo_id,sucursal_id
  INTO v_cantidad,v_costo,v_conocido,v_insumo,v_local FROM movimientos_inventario
  WHERE id=NEW.referencia_id AND tipo_movimiento='AJUSTE_NEGATIVO' FOR UPDATE;
 END IF;
 IF v_local IS DISTINCT FROM NEW.sucursal_id OR v_insumo IS DISTINCT FROM NEW.insumo_id
 OR v_cantidad<=0 OR v_conocido THEN RAISE EXCEPTION 'El costo no esta pendiente en este local'; END IF;
 NEW.cantidad=v_cantidad;NEW.costo_anterior=v_costo;RETURN NEW;
END $$;
CREATE TRIGGER trg_confirmar BEFORE INSERT ON confirmaciones_costo FOR EACH ROW EXECUTE FUNCTION fn_confirmar_costo();
CREATE FUNCTION fn_aplicar_confirmacion_costo() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF NEW.tipo='STOCK' THEN
 UPDATE inventario_sucursal SET costo_unitario_promedio=NEW.costo_unitario,costo_confirmado=true,updated_at=clock_timestamp()
 WHERE sucursal_id=NEW.sucursal_id AND insumo_id=NEW.insumo_id;
 END IF;RETURN NULL;
END $$;
CREATE TRIGGER trg_aplicar AFTER INSERT ON confirmaciones_costo FOR EACH ROW EXECUTE FUNCTION fn_aplicar_confirmacion_costo();

CREATE VIEW v_consumos_costeados AS SELECT c.*,
 coalesce(x.costo_unitario,c.costo_unitario_aplicado) costo_efectivo,
 round(c.cantidad*coalesce(x.costo_unitario,c.costo_unitario_aplicado),6) total_efectivo,
 (x.id IS NOT NULL OR coalesce(c.costo_confirmado,c.costo_unitario_aplicado>0)) conocido
 FROM orden_consumos c LEFT JOIN confirmaciones_costo x ON x.tipo='VENTA' AND x.referencia_id=c.id;
CREATE VIEW v_mermas_costeadas AS SELECT c.*,
 round(c.cantidad*coalesce(x.costo_unitario,c.costo_unitario),6) total_efectivo,
 (x.id IS NOT NULL OR coalesce(c.costo_confirmado,c.costo_unitario>0)) conocido
 FROM registro_mermas c LEFT JOIN confirmaciones_costo x ON x.tipo='MERMA' AND x.referencia_id=c.id;
CREATE VIEW v_movimientos_costeados AS SELECT c.*,
 round(c.cantidad*coalesce(x.costo_unitario,c.costo_unitario_aplicado),6) total_efectivo,
 (x.id IS NOT NULL OR coalesce(c.costo_confirmado,c.costo_unitario_aplicado>0)) conocido
 FROM movimientos_inventario c LEFT JOIN confirmaciones_costo x ON x.tipo='AJUSTE' AND x.referencia_id=c.id;
CREATE OR REPLACE VIEW v_rentabilidad_orden_admin AS
 SELECT v.*,o.estado_cuenta,o.estado_comanda,
 coalesce(l.comision,v.comision_canal) AS comision_para_margen,
 (l.orden_id IS NULL) AS comision_estimada,coalesce(c.costo,0) costo_insumos_historico,
 (coalesce(c.pendiente,false) OR EXISTS(SELECT 1 FROM orden_detalles d WHERE d.orden_id=o.id
 AND NOT EXISTS(SELECT 1 FROM orden_consumos c WHERE c.orden_detalle_id=d.id))) costo_pendiente,
 CASE WHEN NOT coalesce(c.pendiente,false) AND NOT EXISTS(SELECT 1 FROM orden_detalles d WHERE d.orden_id=o.id
 AND NOT EXISTS(SELECT 1 FROM orden_consumos c WHERE c.orden_detalle_id=d.id))
 THEN v.cobro_retenido-coalesce(l.comision,v.comision_canal)-coalesce(c.costo,0) ELSE NULL END margen_tras_comision_y_consumo
 FROM v_totales_orden v JOIN ordenes o ON o.id=v.orden_id
 LEFT JOIN delivery_liquidacion_detalles l ON l.orden_id=o.id
 LEFT JOIN LATERAL(SELECT sum(c.total_efectivo) costo,bool_or(NOT c.conocido) pendiente
 FROM v_consumos_costeados c JOIN orden_detalles d ON d.id=c.orden_detalle_id WHERE d.orden_id=o.id) c ON true;

CREATE OR REPLACE FUNCTION fn_kardex() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_inv inventario_sucursal%ROWTYPE;v_signo int;v_control boolean; BEGIN
 PERFORM fn_exigir_permiso(NEW.usuario_id,NEW.sucursal_id,
 CASE WHEN NEW.tipo_movimiento IN ('APERTURA','AJUSTE_POSITIVO','AJUSTE_NEGATIVO') THEN 'AJUSTAR_INVENTARIO' ELSE 'OPERAR_INVENTARIO' END);
 IF NEW.tipo_movimiento NOT IN ('APERTURA','AJUSTE_POSITIVO','AJUSTE_NEGATIVO') AND pg_trigger_depth()<2 THEN
 RAISE EXCEPTION 'El movimiento se genera desde su documento de origen, no manualmente'; END IF;
 SELECT controla_tandas INTO v_control FROM insumos WHERE id=NEW.insumo_id;
 IF v_control AND NEW.tipo_movimiento IN ('APERTURA','AJUSTE_POSITIVO','AJUSTE_NEGATIVO','COMPRA_PROVEEDOR') THEN
 RAISE EXCEPTION 'El insumo controlado por tandas entra por produccion y sale por consumo o merma'; END IF;
 INSERT INTO inventario_sucursal(sucursal_id,insumo_id) VALUES(NEW.sucursal_id,NEW.insumo_id) ON CONFLICT DO NOTHING;
 SELECT * INTO STRICT v_inv FROM inventario_sucursal WHERE sucursal_id=NEW.sucursal_id AND insumo_id=NEW.insumo_id FOR UPDATE;
 v_signo=CASE WHEN NEW.tipo_movimiento IN ('APERTURA','COMPRA_PROVEEDOR','SALIDA_PRODUCCION','AJUSTE_POSITIVO') THEN 1 ELSE -1 END;
 NEW.stock_anterior=v_inv.stock_actual;
 NEW.stock_posterior=v_inv.stock_actual+v_signo*NEW.cantidad;
 IF NEW.stock_posterior<0 THEN RAISE EXCEPTION 'Stock insuficiente de insumo % en sucursal %',NEW.insumo_id,NEW.sucursal_id; END IF;
 IF v_signo=-1 THEN NEW.costo_unitario_aplicado=v_inv.costo_unitario_promedio; END IF;
 IF v_signo=-1 THEN NEW.costo_confirmado=coalesce(v_inv.costo_confirmado,v_inv.costo_unitario_promedio>0);
 ELSIF NEW.tipo_movimiento='COMPRA_PROVEEDOR' THEN NEW.costo_confirmado=true;
 ELSIF NEW.tipo_movimiento='SALIDA_PRODUCCION' THEN
 SELECT bool_and(coalesce(costo_confirmado,costo_unitario_aplicado>0)) INTO NEW.costo_confirmado FROM tanda_consumos WHERE tanda_id=NEW.tanda_salida_id;
 ELSE NEW.costo_confirmado=coalesce(NEW.costo_confirmado,NEW.costo_unitario_aplicado>0); END IF;
 UPDATE inventario_sucursal SET stock_actual=NEW.stock_posterior,
 costo_confirmado=CASE WHEN v_signo=1 THEN NEW.costo_confirmado AND (v_inv.stock_actual=0 OR coalesce(v_inv.costo_confirmado,v_inv.costo_unitario_promedio>0)) ELSE v_inv.costo_confirmado END,
 costo_unitario_promedio=CASE WHEN v_signo=1 THEN
 round((v_inv.stock_actual*v_inv.costo_unitario_promedio+NEW.cantidad*NEW.costo_unitario_aplicado)/NEW.stock_posterior,6)
 ELSE v_inv.costo_unitario_promedio END,updated_at=clock_timestamp()
 WHERE sucursal_id=NEW.sucursal_id AND insumo_id=NEW.insumo_id;
 RETURN NEW;
END $$;

CREATE OR REPLACE FUNCTION fn_consumo_venta() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE d orden_detalles%ROWTYPE;o ordenes%ROWTYPE; BEGIN
 SELECT * INTO STRICT d FROM orden_detalles WHERE id=NEW.orden_detalle_id;
 SELECT * INTO STRICT o FROM ordenes WHERE id=d.orden_id FOR UPDATE;
 IF o.estado_cuenta='CANCELADA' OR o.estado_comanda='ENTREGADO' THEN RAISE EXCEPTION 'Registrar consumo antes de entregar o cancelar'; END IF;
 PERFORM fn_exigir_permiso(NEW.usuario_id,NEW.sucursal_id,'OPERAR_INVENTARIO');
 IF EXISTS(SELECT 1 FROM tandas_spiedo WHERE insumo_pollo_crudo_id=NEW.insumo_id AND sucursal_id=NEW.sucursal_id) THEN
 RAISE EXCEPTION 'La venta consume pollo cocido; el crudo ya se desconto en produccion'; END IF;
 SELECT costo_unitario_promedio,coalesce(costo_confirmado,costo_unitario_promedio>0) INTO STRICT NEW.costo_unitario_aplicado,NEW.costo_confirmado FROM inventario_sucursal
 WHERE sucursal_id=NEW.sucursal_id AND insumo_id=NEW.insumo_id FOR UPDATE;
 RETURN NEW;
END $$;

CREATE OR REPLACE FUNCTION fn_merma() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE c orden_consumos%ROWTYPE;v_orden bigint;v_mermado numeric; BEGIN
 PERFORM fn_exigir_permiso(NEW.usuario_id,NEW.sucursal_id,'REGISTRAR_MERMA');
 IF NEW.orden_cancelada_id IS NOT NULL AND NOT EXISTS(SELECT 1 FROM ordenes
 WHERE id=NEW.orden_cancelada_id AND sucursal_id=NEW.sucursal_id AND estado_cuenta='CANCELADA') THEN RAISE EXCEPTION 'La orden de origen no esta cancelada'; END IF;
 IF NEW.tratamiento_stock='YA_CONSUMIDO' THEN
 SELECT * INTO STRICT c FROM orden_consumos WHERE id=NEW.consumo_venta_id FOR UPDATE;
 SELECT orden_id INTO v_orden FROM orden_detalles WHERE id=c.orden_detalle_id;
 IF v_orden<>NEW.orden_cancelada_id THEN RAISE EXCEPTION 'Consumo no pertenece a la orden cancelada'; END IF;
 SELECT coalesce(sum(cantidad),0) INTO v_mermado FROM registro_mermas WHERE consumo_venta_id=c.id;
 IF v_mermado+NEW.cantidad>c.cantidad THEN RAISE EXCEPTION 'Merma supera consumo original'; END IF;
 IF NEW.tanda_spiedo_id IS NOT NULL THEN RAISE EXCEPTION 'La tanda ya fue contabilizada en el despacho original'; END IF;
 NEW.costo_unitario=c.costo_unitario_aplicado;NEW.costo_confirmado=coalesce(c.costo_confirmado,c.costo_unitario_aplicado>0);
 ELSE
 SELECT costo_unitario_promedio,coalesce(costo_confirmado,costo_unitario_promedio>0) INTO STRICT NEW.costo_unitario,NEW.costo_confirmado FROM inventario_sucursal
 WHERE sucursal_id=NEW.sucursal_id AND insumo_id=NEW.insumo_id FOR UPDATE;
 IF EXISTS(SELECT 1 FROM insumos WHERE id=NEW.insumo_id AND controla_tandas) AND NEW.tanda_spiedo_id IS NULL THEN RAISE EXCEPTION 'La merma de cocido requiere tanda'; END IF;
 IF NEW.tanda_spiedo_id IS NOT NULL THEN
 UPDATE tandas_spiedo SET pollos_mermados=pollos_mermados+NEW.cantidad
 WHERE id=NEW.tanda_spiedo_id AND estado='LISTO_DESPACHO' AND pollos_listos_para_venta-pollos_vendidos-pollos_mermados>=NEW.cantidad;
 IF NOT FOUND THEN RAISE EXCEPTION 'Tanda insuficiente para registrar merma'; END IF; END IF;
 END IF; RETURN NEW;
END $$;

CREATE OR REPLACE FUNCTION fn_tanda_consumo_editable() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_id bigint;v_estado text; BEGIN
 v_id=CASE WHEN TG_OP='DELETE' THEN OLD.tanda_id ELSE NEW.tanda_id END;
 IF TG_OP='UPDATE' AND pg_trigger_depth()>=2 AND
 (to_jsonb(NEW)-ARRAY['costo_unitario_aplicado','costo_confirmado'])=(to_jsonb(OLD)-ARRAY['costo_unitario_aplicado','costo_confirmado']) THEN RETURN NEW; END IF;
 IF TG_OP='UPDATE' AND (NEW.tanda_id,NEW.sucursal_id) IS DISTINCT FROM (OLD.tanda_id,OLD.sucursal_id) THEN RAISE EXCEPTION 'No mover insumos entre tandas'; END IF;
 SELECT estado INTO STRICT v_estado FROM tandas_spiedo WHERE id=v_id FOR UPDATE;
 IF v_estado<>'BORRADOR' THEN RAISE EXCEPTION 'Consumos de tanda iniciada inmutables'; END IF;
 IF TG_OP='DELETE' THEN RETURN OLD; END IF; RETURN NEW;
END $$;

CREATE OR REPLACE FUNCTION fn_tanda_movimientos() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE c tanda_consumos%ROWTYPE;v_costo numeric;v_conocido boolean; BEGIN
 IF OLD.estado='BORRADOR' AND NEW.estado='EN_FUEGO' THEN
 FOR c IN SELECT * FROM tanda_consumos WHERE tanda_id=NEW.id ORDER BY insumo_id LOOP
 SELECT costo_unitario_promedio,coalesce(costo_confirmado,costo_unitario_promedio>0) INTO STRICT v_costo,v_conocido FROM inventario_sucursal
 WHERE sucursal_id=NEW.sucursal_id AND insumo_id=c.insumo_id FOR UPDATE;
 UPDATE tanda_consumos SET costo_unitario_aplicado=v_costo,costo_confirmado=v_conocido WHERE id=c.id;
 INSERT INTO movimientos_inventario(sucursal_id,insumo_id,usuario_id,tipo_movimiento,cantidad,costo_unitario_aplicado,tanda_consumo_id,motivo,clave_idempotencia)
 VALUES(NEW.sucursal_id,c.insumo_id,NEW.usuario_spiedero_id,'CONSUMO_PRODUCCION',c.cantidad,v_costo,c.id,'Carga tanda '||NEW.numero_tanda,gen_random_uuid());
 END LOOP;
 ELSIF OLD.estado='EN_FUEGO' AND NEW.estado='LISTO_DESPACHO' THEN
 SELECT round(sum(cantidad*costo_unitario_aplicado)/NEW.pollos_listos_para_venta,6) INTO v_costo FROM tanda_consumos WHERE tanda_id=NEW.id;
 INSERT INTO movimientos_inventario(sucursal_id,insumo_id,usuario_id,tipo_movimiento,cantidad,costo_unitario_aplicado,tanda_salida_id,motivo,clave_idempotencia)
 VALUES(NEW.sucursal_id,NEW.insumo_pollo_cocido_id,NEW.usuario_spiedero_id,'SALIDA_PRODUCCION',NEW.pollos_listos_para_venta,v_costo,NEW.id,'Produccion tanda '||NEW.numero_tanda,gen_random_uuid());
 END IF; RETURN NULL;
END $$;
