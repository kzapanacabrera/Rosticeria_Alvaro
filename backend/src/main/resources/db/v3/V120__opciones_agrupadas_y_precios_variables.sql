-- Configuración nueva; conserva documentos, recetas, costos y tickets anteriores.
ALTER TABLE productos ADD COLUMN pedir_opciones boolean NOT NULL DEFAULT true;
ALTER TABLE productos ADD COLUMN version_opciones bigint NOT NULL DEFAULT 1 CHECK(version_opciones>0);
CREATE TABLE producto_grupos_opciones (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 producto_id bigint NOT NULL REFERENCES productos(id),
 nombre varchar(60) NOT NULL CHECK(length(trim(nombre))>0),
 minimo integer NOT NULL DEFAULT 0 CHECK(minimo BETWEEN 0 AND 8),
 maximo integer NOT NULL DEFAULT 1 CHECK(maximo BETWEEN 1 AND 8 AND maximo>=minimo),
 activo boolean NOT NULL DEFAULT true,
 UNIQUE(id,producto_id)
);
ALTER TABLE producto_modificadores ADD COLUMN grupo_opcion_id bigint;
ALTER TABLE producto_modificadores ADD FOREIGN KEY(grupo_opcion_id,producto_id) REFERENCES producto_grupos_opciones(id,producto_id);
ALTER TABLE producto_modificadores DROP CONSTRAINT producto_modificadores_modo_consumo_check;
ALTER TABLE producto_modificadores ADD CONSTRAINT producto_modificadores_modo_consumo_check
 CHECK(modo_consumo IN ('LEGADO','PREFERENCIA','OMITIR','EXTRA','SUSTITUIR'));
ALTER TABLE producto_modificadores DROP CONSTRAINT ck_preferencia_omitir;
ALTER TABLE producto_modificadores ADD CONSTRAINT ck_preferencia_omitir
 CHECK((modo_consumo IN ('OMITIR','SUSTITUIR'))=(insumo_omitido_id IS NOT NULL));
ALTER TABLE orden_detalle_modificadores ADD COLUMN nombre_grupo_aplicado varchar(60);

CREATE FUNCTION fn_revision_opciones() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 UPDATE productos SET version_opciones=version_opciones+1
 WHERE id=CASE WHEN TG_OP='DELETE' THEN OLD.producto_id ELSE NEW.producto_id END;
 IF TG_OP='DELETE' THEN RETURN OLD; END IF; RETURN NEW;
END $$;
CREATE TRIGGER trg_revision_opciones AFTER INSERT OR UPDATE OR DELETE ON producto_modificadores
 FOR EACH ROW EXECUTE FUNCTION fn_revision_opciones();
CREATE TRIGGER trg_revision_opciones AFTER INSERT OR UPDATE OR DELETE ON producto_grupos_opciones
 FOR EACH ROW EXECUTE FUNCTION fn_revision_opciones();
CREATE FUNCTION fn_revision_habilitar_opciones() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 IF NEW.pedir_opciones IS DISTINCT FROM OLD.pedir_opciones THEN NEW.version_opciones=OLD.version_opciones+1; END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_revision_habilitar_opciones BEFORE UPDATE ON productos
 FOR EACH ROW EXECUTE FUNCTION fn_revision_habilitar_opciones();

ALTER TABLE productos_sucursal ADD COLUMN precio_variable boolean NOT NULL DEFAULT false;
ALTER TABLE productos_sucursal ADD COLUMN precio_minimo numeric(12,2);
ALTER TABLE productos_sucursal ADD COLUMN precio_maximo numeric(12,2);
ALTER TABLE productos_sucursal ADD COLUMN precios_rapidos jsonb NOT NULL DEFAULT '[]'::jsonb CHECK(jsonb_typeof(precios_rapidos)='array' AND jsonb_array_length(precios_rapidos)<=8);
ALTER TABLE productos_sucursal ADD COLUMN revision_precio bigint NOT NULL DEFAULT 1 CHECK(revision_precio>0);
ALTER TABLE productos_sucursal ADD CONSTRAINT ck_precio_variable CHECK(
 (NOT precio_variable AND precio_minimo IS NULL AND precio_maximo IS NULL AND precios_rapidos='[]'::jsonb)
 OR (precio_variable AND precio_minimo>0 AND precio_maximo>=precio_minimo AND precio_venta=precio_minimo));
CREATE FUNCTION fn_revision_precio() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 IF TG_OP='UPDATE' AND (NEW.precio_venta,NEW.precio_variable,NEW.precio_minimo,NEW.precio_maximo,NEW.precios_rapidos)
 IS DISTINCT FROM (OLD.precio_venta,OLD.precio_variable,OLD.precio_minimo,OLD.precio_maximo,OLD.precios_rapidos)
 THEN NEW.revision_precio=OLD.revision_precio+1; END IF;
 IF NEW.precio_variable AND EXISTS(SELECT 1 FROM jsonb_array_elements_text(NEW.precios_rapidos) e WHERE e::numeric<NEW.precio_minimo OR e::numeric>NEW.precio_maximo OR e::numeric<>round(e::numeric,2)) THEN RAISE EXCEPTION 'Precio rápido fuera del rango'; END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_revision_precio BEFORE INSERT OR UPDATE ON productos_sucursal FOR EACH ROW EXECUTE FUNCTION fn_revision_precio();

CREATE FUNCTION fn_grupo_opcion_elegida() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE op record;g producto_grupos_opciones%ROWTYPE;BEGIN
 SELECT pm.*,p.pedir_opciones INTO STRICT op FROM orden_detalles d JOIN productos p ON p.id=d.producto_id
 JOIN producto_modificadores pm ON pm.producto_id=d.producto_id AND pm.modificador_id=NEW.modificador_id WHERE d.id=NEW.orden_detalle_id;
 IF op.es_preferencia_mostrador AND NOT op.pedir_opciones THEN RAISE EXCEPTION 'Las opciones del producto están deshabilitadas'; END IF;
 IF op.grupo_opcion_id IS NOT NULL THEN
 SELECT * INTO STRICT g FROM producto_grupos_opciones WHERE id=op.grupo_opcion_id AND activo FOR SHARE;
 IF (SELECT count(*) FROM orden_detalle_modificadores m JOIN producto_modificadores pm ON pm.modificador_id=m.modificador_id AND pm.producto_id=op.producto_id WHERE m.orden_detalle_id=NEW.orden_detalle_id AND pm.grupo_opcion_id=g.id)>=g.maximo THEN RAISE EXCEPTION 'Demasiadas opciones del mismo grupo'; END IF;
 NEW.nombre_grupo_aplicado=g.nombre;
 END IF; RETURN NEW;
END $$;
CREATE TRIGGER trg_a_grupo_opcion BEFORE INSERT ON orden_detalle_modificadores FOR EACH ROW EXECUTE FUNCTION fn_grupo_opcion_elegida();

CREATE OR REPLACE FUNCTION fn_copiar_modificador() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE d orden_detalles%ROWTYPE;v_modalidad text;op record;v_cantidad numeric;BEGIN
 SELECT * INTO STRICT d FROM orden_detalles WHERE id=NEW.orden_detalle_id;
 SELECT modalidad INTO STRICT v_modalidad FROM ordenes WHERE id=d.orden_id;
 SELECT * INTO STRICT op FROM producto_modificadores WHERE producto_id=d.producto_id AND modificador_id=NEW.modificador_id;
 IF op.modo_consumo IN ('OMITIR','SUSTITUIR') THEN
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
CREATE FUNCTION fn_validar_grupos_pedido() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 IF NEW.estado_cuenta='CERRADA' AND OLD.estado_cuenta<>'CERRADA' AND EXISTS(
 SELECT 1 FROM orden_detalles d JOIN productos p ON p.id=d.producto_id AND p.pedir_opciones
 JOIN producto_grupos_opciones g ON g.producto_id=p.id AND g.activo
 WHERE d.orden_id=NEW.id AND (SELECT count(*) FROM orden_detalle_modificadores m JOIN producto_modificadores pm ON pm.modificador_id=m.modificador_id AND pm.producto_id=p.id WHERE m.orden_detalle_id=d.id AND pm.grupo_opcion_id=g.id) NOT BETWEEN g.minimo AND g.maximo)
 THEN RAISE EXCEPTION 'Completa las opciones obligatorias del pedido'; END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_validar_grupos_pedido BEFORE UPDATE ON ordenes FOR EACH ROW EXECUTE FUNCTION fn_validar_grupos_pedido();
CREATE INDEX ix_grupos_producto ON producto_grupos_opciones(producto_id,id);
