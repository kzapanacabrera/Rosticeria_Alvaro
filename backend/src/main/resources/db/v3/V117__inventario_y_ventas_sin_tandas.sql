-- Retiro del control por horno. Es un cambio de metadatos, no una conversion
-- de pollo ni una reposicion: conserva stock, costos, recetas y documentos.
UPDATE insumos SET controla_tandas=false WHERE controla_tandas;
ALTER TABLE insumos ADD CONSTRAINT ck_insumos_sin_tandas CHECK (NOT controla_tandas);

-- Con todos los insumos fuera de control por tandas, fn_consumir_detalle y
-- fn_merma aplican directamente el kardex existente, sin asignaciones de horno.
-- Los documentos antiguos de produccion se conservan inmutables para auditoria.
CREATE FUNCTION fn_produccion_retirada() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 RAISE EXCEPTION 'El control de hornos y tandas fue retirado; utilice inventario';
END $$;
CREATE TRIGGER trg_a_produccion_retirada BEFORE INSERT OR UPDATE OR DELETE ON tandas_spiedo
 FOR EACH ROW EXECUTE FUNCTION fn_produccion_retirada();
CREATE TRIGGER trg_a_produccion_retirada BEFORE INSERT OR UPDATE OR DELETE ON tanda_consumos
 FOR EACH ROW EXECUTE FUNCTION fn_produccion_retirada();
CREATE TRIGGER trg_a_produccion_retirada BEFORE INSERT OR UPDATE OR DELETE ON tanda_despachos
 FOR EACH ROW EXECUTE FUNCTION fn_produccion_retirada();
