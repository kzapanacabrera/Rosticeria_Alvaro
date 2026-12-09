ALTER TABLE productos ADD COLUMN archivado_at timestamptz;
ALTER TABLE productos ADD COLUMN archivado_por bigint REFERENCES usuarios;
ALTER TABLE productos ADD CONSTRAINT ck_producto_archivado CHECK
 ((archivado_at IS NULL)=(archivado_por IS NULL) AND (archivado_at IS NULL OR NOT activo));
