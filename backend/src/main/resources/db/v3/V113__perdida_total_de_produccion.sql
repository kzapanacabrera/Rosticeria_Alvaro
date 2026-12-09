-- Una tanda perdida ya consumio sus insumos al iniciar; no se vuelve a descontar.
ALTER TABLE tandas_spiedo DROP CONSTRAINT tandas_spiedo_estado_check;
ALTER TABLE tandas_spiedo ADD CONSTRAINT tandas_spiedo_estado_check CHECK(estado IN ('BORRADOR','EN_FUEGO','LISTO_DESPACHO','CERRADO','PERDIDA'));
CREATE TABLE perdidas_produccion (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 tanda_id bigint NOT NULL UNIQUE,sucursal_id bigint NOT NULL,usuario_id bigint NOT NULL,
 motivo text NOT NULL CHECK(length(trim(motivo))>0),clave_operacion uuid NOT NULL UNIQUE,
 created_at timestamptz NOT NULL DEFAULT now(),
 FOREIGN KEY(tanda_id,sucursal_id) REFERENCES tandas_spiedo(id,sucursal_id),
 FOREIGN KEY(usuario_id,sucursal_id) REFERENCES usuario_sucursales(usuario_id,sucursal_id)
);
CREATE TABLE perdidas_produccion_detalles (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,perdida_id bigint NOT NULL REFERENCES perdidas_produccion(id),
 consumo_id bigint NOT NULL UNIQUE REFERENCES tanda_consumos(id),
 sucursal_id bigint NOT NULL,insumo_id bigint NOT NULL REFERENCES insumos(id),
 cantidad numeric(16,6) NOT NULL CHECK(cantidad>0),costo_unitario numeric(16,6) NOT NULL CHECK(costo_unitario>=0),
 costo_confirmado boolean NOT NULL,created_at timestamptz NOT NULL DEFAULT now(),
 FOREIGN KEY(consumo_id,sucursal_id,insumo_id) REFERENCES tanda_consumos(id,sucursal_id,insumo_id)
);
CREATE TRIGGER trg_inmutable BEFORE UPDATE OR DELETE ON perdidas_produccion FOR EACH ROW EXECUTE FUNCTION fn_inmutable();
CREATE TRIGGER trg_inmutable BEFORE UPDATE OR DELETE ON perdidas_produccion_detalles FOR EACH ROW EXECUTE FUNCTION fn_inmutable();
CREATE TRIGGER trg_auditar AFTER INSERT ON perdidas_produccion FOR EACH ROW EXECUTE FUNCTION fn_auditar();
CREATE FUNCTION fn_perdida_produccion() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE t tandas_spiedo%ROWTYPE; BEGIN
 PERFORM fn_exigir_permiso(NEW.usuario_id,NEW.sucursal_id,'GESTIONAR_TANDAS_SPIEDO');
 PERFORM fn_exigir_permiso(NEW.usuario_id,NEW.sucursal_id,'REGISTRAR_MERMA');
 SELECT * INTO STRICT t FROM tandas_spiedo WHERE id=NEW.tanda_id AND sucursal_id=NEW.sucursal_id FOR UPDATE;
 IF t.estado<>'EN_FUEGO' THEN RAISE EXCEPTION 'Solo se registra perdida total de una tanda en coccion'; END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_validar BEFORE INSERT ON perdidas_produccion FOR EACH ROW EXECUTE FUNCTION fn_perdida_produccion();
CREATE FUNCTION fn_aplicar_perdida_produccion() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 INSERT INTO perdidas_produccion_detalles(perdida_id,consumo_id,sucursal_id,insumo_id,cantidad,costo_unitario,costo_confirmado)
 SELECT NEW.id,c.id,c.sucursal_id,c.insumo_id,c.cantidad,c.costo_unitario_aplicado,
 coalesce(m.costo_confirmado,c.costo_confirmado,c.costo_unitario_aplicado>0)
 FROM tanda_consumos c LEFT JOIN movimientos_inventario m ON m.tanda_consumo_id=c.id WHERE c.tanda_id=NEW.tanda_id;
 UPDATE tandas_spiedo SET estado='PERDIDA',hora_real_finalizado=clock_timestamp() WHERE id=NEW.tanda_id;
 RETURN NULL;
END $$;
CREATE TRIGGER trg_aplicar AFTER INSERT ON perdidas_produccion FOR EACH ROW EXECUTE FUNCTION fn_aplicar_perdida_produccion();
CREATE FUNCTION fn_detalle_perdida_origen() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF pg_trigger_depth()<2 THEN RAISE EXCEPTION 'El detalle se genera desde su documento de perdida'; END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_origen BEFORE INSERT ON perdidas_produccion_detalles FOR EACH ROW EXECUTE FUNCTION fn_detalle_perdida_origen();
ALTER TABLE confirmaciones_costo DROP CONSTRAINT confirmaciones_costo_tipo_check;
ALTER TABLE confirmaciones_costo ADD CONSTRAINT confirmaciones_costo_tipo_check CHECK(tipo IN ('STOCK','VENTA','MERMA','AJUSTE','PRODUCCION'));
CREATE VIEW v_perdidas_produccion_costeadas AS SELECT c.*,
 round(c.cantidad*coalesce(x.costo_unitario,c.costo_unitario),6) total_efectivo,
 (x.id IS NOT NULL OR c.costo_confirmado) conocido
 FROM perdidas_produccion_detalles c LEFT JOIN confirmaciones_costo x ON x.tipo='PRODUCCION' AND x.referencia_id=c.id;

CREATE OR REPLACE FUNCTION fn_consumo_venta() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE d orden_detalles%ROWTYPE;o ordenes%ROWTYPE; BEGIN
 SELECT * INTO STRICT d FROM orden_detalles WHERE id=NEW.orden_detalle_id;
 SELECT * INTO STRICT o FROM ordenes WHERE id=d.orden_id FOR UPDATE;
 IF o.estado_cuenta='CANCELADA' OR o.estado_comanda='ENTREGADO' THEN RAISE EXCEPTION 'Registrar consumo antes de entregar o cancelar'; END IF;
 PERFORM fn_exigir_permiso(NEW.usuario_id,NEW.sucursal_id,'OPERAR_INVENTARIO');
 -- Cada flujo consume exclusivamente el saldo disponible de su propio insumo.
 -- La existencia de una tanda antigua no cambia la receta ni prohíbe vender el crudo restante.
 SELECT costo_unitario_promedio,coalesce(costo_confirmado,costo_unitario_promedio>0) INTO STRICT NEW.costo_unitario_aplicado,NEW.costo_confirmado FROM inventario_sucursal
 WHERE sucursal_id=NEW.sucursal_id AND insumo_id=NEW.insumo_id FOR UPDATE;
 RETURN NEW;
END $$;
CREATE OR REPLACE FUNCTION fn_tanda_estado() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_crudo insumos%ROWTYPE;v_cocido insumos%ROWTYPE; BEGIN
 IF TG_OP='INSERT' THEN
 IF NEW.estado<>'BORRADOR' OR NEW.pollos_listos_para_venta<>0 OR NEW.pollos_vendidos<>0 OR NEW.pollos_mermados<>0 THEN RAISE EXCEPTION 'Crear tanda en borrador y sin produccion'; END IF;
 SELECT * INTO STRICT v_crudo FROM insumos WHERE id=NEW.insumo_pollo_crudo_id;
 SELECT * INTO STRICT v_cocido FROM insumos WHERE id=NEW.insumo_pollo_cocido_id;
 IF v_crudo.naturaleza<>'CRUDO' OR NOT v_cocido.controla_tandas OR v_crudo.unidad_medida_id<>v_cocido.unidad_medida_id THEN
 RAISE EXCEPTION 'Definir crudo y elaborado controlado por tanda en la misma unidad base (pollo equivalente)'; END IF;
 RETURN NEW; END IF;
 IF pg_trigger_depth()>=2 AND (to_jsonb(NEW)-ARRAY['pollos_vendidos','pollos_mermados'])=
 (to_jsonb(OLD)-ARRAY['pollos_vendidos','pollos_mermados']) THEN RETURN NEW; END IF;
 IF (NEW.pollos_vendidos,NEW.pollos_mermados) IS DISTINCT FROM (OLD.pollos_vendidos,OLD.pollos_mermados) THEN
 RAISE EXCEPTION 'Los contadores se calculan desde despachos y mermas'; END IF;
 IF OLD.estado<>'BORRADOR' AND (to_jsonb(NEW)-ARRAY['estado','pollos_listos_para_venta','hora_real_finalizado'])
 IS DISTINCT FROM (to_jsonb(OLD)-ARRAY['estado','pollos_listos_para_venta','hora_real_finalizado']) THEN RAISE EXCEPTION 'Datos de carga inmutables desde inicio'; END IF;
 IF OLD.estado='BORRADOR' AND NEW.estado='EN_FUEGO' THEN
 PERFORM fn_exigir_permiso(NEW.usuario_spiedero_id,NEW.sucursal_id,'GESTIONAR_TANDAS_SPIEDO');
 IF NOT EXISTS(SELECT 1 FROM tanda_consumos WHERE tanda_id=NEW.id AND insumo_id=NEW.insumo_pollo_crudo_id AND cantidad=NEW.total_pollos_crudos_cargados) THEN
 RAISE EXCEPTION 'El consumo de crudo debe coincidir con la carga'; END IF;
 IF NEW.total_pollos_crudos_cargados>NEW.espadas_cargadas*NEW.pollos_por_espada THEN RAISE EXCEPTION 'Carga supera capacidad declarada'; END IF;
 NEW.hora_inicio_fuego=coalesce(NEW.hora_inicio_fuego,clock_timestamp());
 IF NEW.pollos_listos_para_venta<>0 THEN RAISE EXCEPTION 'No declarar produccion lista al iniciar'; END IF;
 ELSIF OLD.estado='EN_FUEGO' AND NEW.estado='LISTO_DESPACHO' THEN
 IF NEW.pollos_listos_para_venta<=0 THEN RAISE EXCEPTION 'Declarar produccion obtenida'; END IF;
 NEW.hora_real_finalizado=coalesce(NEW.hora_real_finalizado,clock_timestamp());
 ELSIF OLD.estado='EN_FUEGO' AND NEW.estado='PERDIDA' THEN
 IF NEW.pollos_listos_para_venta<>0 OR NOT EXISTS(SELECT 1 FROM perdidas_produccion WHERE tanda_id=NEW.id) THEN
 RAISE EXCEPTION 'Registrar el documento de perdida total antes de finalizar la tanda'; END IF;
 NEW.hora_real_finalizado=clock_timestamp();
 ELSIF OLD.estado='LISTO_DESPACHO' AND NEW.estado='CERRADO' THEN
 IF NEW.pollos_listos_para_venta<>OLD.pollos_listos_para_venta OR
 NEW.pollos_vendidos+NEW.pollos_mermados<>NEW.pollos_listos_para_venta THEN RAISE EXCEPTION 'Cerrar solamente cuando la tanda este agotada o mermada'; END IF;
 ELSIF NEW.estado<>OLD.estado OR OLD.estado<>'BORRADOR' THEN RAISE EXCEPTION 'Transicion de tanda invalida'; END IF;
 RETURN NEW;
END $$;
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
 ELSE
  SELECT cantidad,costo_unitario_aplicado,coalesce(costo_confirmado,costo_unitario_aplicado>0),insumo_id,sucursal_id
  INTO v_cantidad,v_costo,v_conocido,v_insumo,v_local FROM movimientos_inventario
  WHERE id=NEW.referencia_id AND tipo_movimiento='AJUSTE_NEGATIVO' FOR UPDATE;
 END IF;
 IF v_local IS DISTINCT FROM NEW.sucursal_id OR v_insumo IS DISTINCT FROM NEW.insumo_id
 OR v_cantidad<=0 OR v_conocido THEN RAISE EXCEPTION 'El costo no esta pendiente en este local'; END IF;
 NEW.cantidad=v_cantidad;NEW.costo_anterior=v_costo;RETURN NEW;
END $$;
