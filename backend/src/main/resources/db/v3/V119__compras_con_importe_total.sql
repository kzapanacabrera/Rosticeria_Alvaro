-- Conserva columnas, dependencias y todos los importes históricos. No repite
-- recepciones ni actualiza documentos, existencias, costos o movimientos.
ALTER TABLE compra_detalles ADD COLUMN importe_total_declarado numeric(12,2)
 CHECK (importe_total_declarado >= 0);
-- DROP EXPRESSION conserva el valor materializado y las vistas que lo utilizan.
-- Desde ahora el trigger calcula el mismo campo para entradas antiguas y nuevas.
ALTER TABLE compra_detalles ALTER COLUMN total_linea DROP EXPRESSION;
ALTER TABLE compra_detalles ALTER COLUMN total_linea SET NOT NULL;

CREATE FUNCTION fn_compra_importe_total() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 IF NEW.importe_total_declarado IS NULL THEN
  NEW.total_linea=round(NEW.cantidad_compra*NEW.precio_unitario_compra,2);
 ELSE
  NEW.total_linea=NEW.importe_total_declarado;
  NEW.precio_unitario_compra=round(NEW.importe_total_declarado/NEW.cantidad_compra,6);
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_00_compra_importe_total BEFORE INSERT OR UPDATE ON compra_detalles
 FOR EACH ROW EXECUTE FUNCTION fn_compra_importe_total();
ALTER TABLE compra_detalles ADD CONSTRAINT ck_compra_importe_total
 CHECK (total_linea=coalesce(importe_total_declarado,round(cantidad_compra*precio_unitario_compra,2)));
COMMENT ON COLUMN compra_detalles.importe_total_declarado IS
 'Importe total indicado para la línea completa. NULL conserva el cálculo histórico por presentación. total_linea es el importe financiero canónico.';
