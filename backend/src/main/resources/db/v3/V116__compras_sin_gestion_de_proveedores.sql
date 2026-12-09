-- Se retira la gestion de proveedores sin reescribir compras ni documentos anteriores.
-- Las compras nuevas de la aplicacion no asignan proveedor. La FK historica se conserva.
ALTER TABLE compras ALTER COLUMN proveedor_id DROP NOT NULL;

CREATE OR REPLACE FUNCTION fn_compra_proveedor_snapshot() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 IF NEW.proveedor_id IS NULL THEN
  NEW.proveedor_nombre_aplicado='Compra de insumos';
 ELSE
  SELECT razon_social INTO STRICT NEW.proveedor_nombre_aplicado
   FROM proveedores WHERE id=NEW.proveedor_id AND activo;
 END IF;
 RETURN NEW;
END $$;

-- Sin proveedor, el comprobante se identifica dentro del local; una referencia
-- INTERNO-UUID sigue permitiendo registrar compras sin comprobante de papel.
CREATE UNIQUE INDEX uq_compra_comprobante_sin_proveedor
 ON compras(sucursal_id,documento_proveedor) WHERE proveedor_id IS NULL;
