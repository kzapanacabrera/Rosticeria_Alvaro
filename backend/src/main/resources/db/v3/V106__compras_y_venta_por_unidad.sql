ALTER TABLE proveedores ALTER COLUMN nit_ci DROP NOT NULL;
ALTER TABLE compras ADD COLUMN clave_operacion uuid UNIQUE;
ALTER TABLE compras ADD COLUMN solicitud_registro jsonb;
ALTER TABLE compras ADD COLUMN proveedor_nombre_aplicado varchar(150);
-- La inmutabilidad de V3 se conserva. Solo permite completar la columna nueva
-- de documentos anteriores, sin alterar ningun otro dato ni repetir recepcion.
-- Tras el NOT NULL de abajo esa excepcion no vuelve a ser alcanzable.
CREATE OR REPLACE FUNCTION fn_compra_estado() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 IF TG_OP='INSERT' THEN
  IF NEW.estado<>'BORRADOR' THEN RAISE EXCEPTION 'Crear la compra como BORRADOR'; END IF;
  RETURN NEW;
 END IF;
 IF OLD.estado='RECIBIDA' THEN
  IF OLD.proveedor_nombre_aplicado IS NULL AND NEW.proveedor_nombre_aplicado IS NOT NULL
   AND (to_jsonb(NEW)-'proveedor_nombre_aplicado')=(to_jsonb(OLD)-'proveedor_nombre_aplicado') THEN RETURN NEW; END IF;
  RAISE EXCEPTION 'Compra recibida inmutable; una devolucion de proveedor requiere documento compensatorio';
 END IF;
 IF NEW.estado='RECIBIDA' THEN
  PERFORM fn_exigir_permiso(NEW.usuario_id,NEW.sucursal_id,'RECIBIR_COMPRA');
  IF NOT EXISTS(SELECT 1 FROM compra_detalles WHERE compra_id=NEW.id) THEN RAISE EXCEPTION 'Compra sin detalles'; END IF;
  NEW.fecha_recepcion=coalesce(NEW.fecha_recepcion,clock_timestamp());
 END IF;
 RETURN NEW;
END $$;
UPDATE compras c SET proveedor_nombre_aplicado=p.razon_social FROM proveedores p WHERE p.id=c.proveedor_id;
CREATE FUNCTION fn_compra_proveedor_snapshot() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 SELECT razon_social INTO STRICT NEW.proveedor_nombre_aplicado FROM proveedores WHERE id=NEW.proveedor_id AND activo;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_compra_proveedor_snapshot BEFORE INSERT ON compras FOR EACH ROW EXECUTE FUNCTION fn_compra_proveedor_snapshot();
ALTER TABLE compras ALTER COLUMN proveedor_nombre_aplicado SET NOT NULL;
ALTER TABLE compras ADD CONSTRAINT ck_compra_peticion CHECK((clave_operacion IS NULL)=(solicitud_registro IS NULL));

ALTER TABLE productos ADD COLUMN tipo_venta varchar(15) NOT NULL DEFAULT 'RECETA' CHECK(tipo_venta IN ('RECETA','DIRECTA'));

-- Un quintal no tiene peso fijo: el contenido pertenece a cada presentacion.
INSERT INTO unidades_medida(codigo,nombre,simbolo,permite_decimales) VALUES
 ('QUINTAL','Quintal','qq',true),('PAQUETE','Paquete o caja','paq',true) ON CONFLICT(codigo) DO NOTHING;

CREATE FUNCTION fn_presentacion_base() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 INSERT INTO insumo_presentaciones(insumo_id,nombre,unidad_compra_id,factor_a_unidad_base)
 SELECT NEW.id,'Unidad de inventario ('||simbolo||')',id,1 FROM unidades_medida WHERE id=NEW.unidad_medida_id;
 RETURN NULL;
END $$;
CREATE TRIGGER trg_presentacion_base AFTER INSERT ON insumos FOR EACH ROW EXECUTE FUNCTION fn_presentacion_base();
INSERT INTO insumo_presentaciones(insumo_id,nombre,unidad_compra_id,factor_a_unidad_base)
 SELECT i.id,'Unidad de inventario ('||u.simbolo||')',u.id,1 FROM insumos i JOIN unidades_medida u ON u.id=i.unidad_medida_id
 WHERE NOT EXISTS(SELECT 1 FROM insumo_presentaciones ip WHERE ip.insumo_id=i.id AND ip.unidad_compra_id=u.id AND ip.factor_a_unidad_base=1)
 ON CONFLICT(insumo_id,nombre) DO NOTHING;
