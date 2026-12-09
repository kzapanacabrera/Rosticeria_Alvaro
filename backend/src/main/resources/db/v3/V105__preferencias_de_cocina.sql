ALTER TABLE producto_modificadores ADD COLUMN activo boolean NOT NULL DEFAULT true;
ALTER TABLE producto_modificadores ADD COLUMN es_preferencia_mostrador boolean NOT NULL DEFAULT false;
ALTER TABLE producto_modificadores ADD COLUMN grupo_exclusion varchar(30);
ALTER TABLE producto_modificadores ADD COLUMN modo_consumo varchar(15) NOT NULL DEFAULT 'LEGADO'
 CHECK(modo_consumo IN ('LEGADO','PREFERENCIA','OMITIR','EXTRA'));
ALTER TABLE producto_modificadores ADD COLUMN insumo_omitido_id bigint REFERENCES insumos ON DELETE RESTRICT;
ALTER TABLE producto_modificadores ADD CONSTRAINT ck_preferencia_omitir CHECK
 ((modo_consumo='OMITIR')=(insumo_omitido_id IS NOT NULL));
ALTER TABLE producto_modificadores ADD CONSTRAINT ck_preferencia_grupo CHECK
 (grupo_exclusion IS NULL OR (grupo_exclusion='CORTE' AND modo_consumo='PREFERENCIA'));

-- Conserva los modificadores anteriores. Las nuevas preferencias no tienen recargo.
CREATE OR REPLACE FUNCTION fn_modificador_elegido() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE d orden_detalles%ROWTYPE;o ordenes%ROWTYPE;op record; BEGIN
 SELECT * INTO STRICT d FROM orden_detalles WHERE id=NEW.orden_detalle_id FOR UPDATE;
 SELECT * INTO STRICT o FROM ordenes WHERE id=d.orden_id FOR UPDATE;
 IF o.estado_cuenta<>'ABIERTA' OR EXISTS(SELECT 1 FROM orden_pagos WHERE orden_id=o.id)
 OR EXISTS(SELECT 1 FROM orden_consumos WHERE orden_detalle_id=d.id) THEN RAISE EXCEPTION 'No agregar modificadores despues de cobrar o consumir'; END IF;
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
 IF op.modo_consumo='OMITIR' THEN
  SELECT sum(cantidad_bruta) INTO v_cantidad FROM recetas_escandallo
   WHERE receta_id=d.receta_id AND insumo_id=op.insumo_omitido_id AND aplica_modalidad IN ('TODAS',v_modalidad);
  IF coalesce(v_cantidad,0)<=0 THEN RAISE EXCEPTION 'El ingrediente a omitir no forma parte de esta receta y modalidad'; END IF;
  INSERT INTO orden_modificador_insumos(seleccion_id,insumo_id,cantidad_delta_aplicada) VALUES(NEW.id,op.insumo_omitido_id,-v_cantidad);
 ELSE
  INSERT INTO orden_modificador_insumos(seleccion_id,insumo_id,cantidad_delta_aplicada)
  SELECT NEW.id,insumo_id,cantidad_delta FROM modificador_insumos WHERE modificador_id=NEW.modificador_id;
 END IF;
 RETURN NULL;
END $$;

INSERT INTO permisos(codigo,modulo,descripcion) VALUES('GESTIONAR_COMANDAS','VENTAS','Consultar preferencias y marcar pedidos listos o entregados');
INSERT INTO rol_permisos(rol_id,permiso_id) SELECT r.id,p.id FROM roles r CROSS JOIN permisos p
 WHERE r.codigo IN ('ADMIN','GERENTE','COCINA') AND p.codigo='GESTIONAR_COMANDAS';
