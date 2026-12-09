-- Presentación por local. Los tickets existentes conservan su JSON y numeración V3.
CREATE TABLE configuracion_ticket (
 sucursal_id bigint PRIMARY KEY REFERENCES sucursales ON DELETE RESTRICT,
 contenido jsonb NOT NULL CHECK(jsonb_typeof(contenido)='object'),
 revision bigint NOT NULL DEFAULT 1 CHECK(revision>0),
 updated_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE TRIGGER trg_audit_configuracion_ticket AFTER INSERT OR UPDATE OR DELETE ON configuracion_ticket
 FOR EACH ROW EXECUTE FUNCTION fn_auditar();
