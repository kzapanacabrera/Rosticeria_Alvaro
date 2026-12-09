CREATE TABLE reversiones_gasto (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 gasto_id bigint NOT NULL UNIQUE, sucursal_id bigint NOT NULL, usuario_id bigint NOT NULL,
 monto_recuperado numeric(12,2) NOT NULL CHECK(monto_recuperado>=0),
 medio varchar(10) NOT NULL CHECK(medio IN ('CAJA','BANCO','NINGUNO')),
 motivo text NOT NULL CHECK(length(btrim(motivo))>0),referencia varchar(250),
 movimiento_caja_id bigint UNIQUE REFERENCES movimientos_caja,
 clave uuid NOT NULL UNIQUE, created_at timestamptz NOT NULL DEFAULT now(),
 FOREIGN KEY(gasto_id,sucursal_id) REFERENCES gastos_operativos(id,sucursal_id),
 FOREIGN KEY(usuario_id,sucursal_id) REFERENCES usuario_sucursales,
 CHECK((medio='CAJA')=(movimiento_caja_id IS NOT NULL)),
 CHECK((medio='NINGUNO')=(monto_recuperado=0)),
 CHECK(medio<>'BANCO' OR nullif(btrim(referencia),'') IS NOT NULL)
);
CREATE INDEX idx_reversiones_gasto_fecha ON reversiones_gasto(sucursal_id,created_at);
CREATE FUNCTION fn_gasto_no_anulado() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF NEW.gasto_id IS NOT NULL THEN
  PERFORM 1 FROM gastos_operativos WHERE id=NEW.gasto_id FOR UPDATE;
  IF EXISTS(SELECT 1 FROM reversiones_gasto WHERE gasto_id=NEW.gasto_id) THEN RAISE EXCEPTION 'El gasto esta anulado'; END IF;
 END IF; RETURN NEW;
END $$;
CREATE TRIGGER trg_no_pagar_gasto_anulado BEFORE INSERT ON pagos_administrativos FOR EACH ROW EXECUTE FUNCTION fn_gasto_no_anulado();
CREATE FUNCTION fn_reversion_gasto() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE g gastos_operativos%ROWTYPE; v_pagado numeric; m movimientos_caja%ROWTYPE;
BEGIN
 PERFORM fn_exigir_permiso(NEW.usuario_id,NEW.sucursal_id,'AUTORIZAR_RETIRO');
 SELECT * INTO STRICT g FROM gastos_operativos WHERE id=NEW.gasto_id AND sucursal_id=NEW.sucursal_id FOR UPDATE;
 SELECT CASE WHEN g.medio_desembolso='PENDIENTE' THEN coalesce(sum(monto),0) ELSE g.monto END
 INTO v_pagado FROM pagos_administrativos WHERE gasto_id=g.id;
 IF NEW.monto_recuperado<>v_pagado THEN RAISE EXCEPTION 'Debe recuperar el importe pagado antes de anular'; END IF;
 IF NEW.medio='CAJA' THEN
  SELECT * INTO STRICT m FROM movimientos_caja WHERE id=NEW.movimiento_caja_id;
  IF m.sucursal_id<>NEW.sucursal_id OR m.usuario_id<>NEW.usuario_id OR m.tipo<>'INGRESO_EXTRA'
    OR m.monto<>NEW.monto_recuperado OR m.clave_idempotencia<>NEW.clave THEN RAISE EXCEPTION 'Recuperacion y entrada de caja no coinciden'; END IF;
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_reversion_gasto BEFORE INSERT ON reversiones_gasto FOR EACH ROW EXECUTE FUNCTION fn_reversion_gasto();
CREATE TRIGGER trg_inmutable BEFORE UPDATE OR DELETE ON reversiones_gasto FOR EACH ROW EXECUTE FUNCTION fn_inmutable();
CREATE TRIGGER trg_auditoria AFTER INSERT ON reversiones_gasto FOR EACH ROW EXECUTE FUNCTION fn_auditar();
