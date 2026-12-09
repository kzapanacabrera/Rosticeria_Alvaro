-- Documentos nuevos; ningún movimiento histórico se reescribe.
CREATE TABLE operaciones_administrativas (
 clave uuid PRIMARY KEY, sucursal_id bigint NOT NULL REFERENCES sucursales,
 usuario_id bigint NOT NULL, clase varchar(40) NOT NULL, contenido jsonb NOT NULL,
 resultado_id bigint NOT NULL, created_at timestamptz NOT NULL DEFAULT now(),
 FOREIGN KEY(usuario_id,sucursal_id) REFERENCES usuario_sucursales
);
CREATE TABLE pagos_administrativos (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 sucursal_id bigint NOT NULL REFERENCES sucursales, usuario_id bigint NOT NULL,
 compra_id bigint, gasto_id bigint, medio varchar(10) NOT NULL CHECK(medio IN ('CAJA','BANCO')),
 monto numeric(12,2) NOT NULL CHECK(monto>0), referencia varchar(250),
 movimiento_caja_id bigint UNIQUE REFERENCES movimientos_caja,
 clave uuid NOT NULL UNIQUE, created_at timestamptz NOT NULL DEFAULT now(),
 FOREIGN KEY(usuario_id,sucursal_id) REFERENCES usuario_sucursales,
 FOREIGN KEY(compra_id,sucursal_id) REFERENCES compras(id,sucursal_id),
 FOREIGN KEY(gasto_id,sucursal_id) REFERENCES gastos_operativos(id,sucursal_id),
 CHECK(num_nonnulls(compra_id,gasto_id)=1),
 CHECK((medio='CAJA')=(movimiento_caja_id IS NOT NULL)),
 CHECK(medio<>'BANCO' OR nullif(btrim(referencia),'') IS NOT NULL)
);
CREATE INDEX idx_pagos_admin_compra ON pagos_administrativos(compra_id);
CREATE INDEX idx_pagos_admin_gasto ON pagos_administrativos(gasto_id);
CREATE INDEX idx_pagos_admin_sucursal_fecha ON pagos_administrativos(sucursal_id,created_at);
ALTER TABLE registro_mermas ADD COLUMN clave_operacion uuid UNIQUE;

-- Los pagos de proveedor tienen una clasificación propia, sin inflar gastos operativos.
ALTER TABLE movimientos_caja DROP CONSTRAINT movimientos_caja_tipo_check;
ALTER TABLE movimientos_caja ADD CONSTRAINT movimientos_caja_tipo_check CHECK(tipo IN
 ('INGRESO_EXTRA','EGRESO_GASTO_MENOR','EGRESO_ADELANTO','RETIRO_PROPIETARIO','PAGO_PROVEEDOR'));

CREATE FUNCTION fn_pago_administrativo() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_total numeric; v_pagado numeric; v_estado text; m movimientos_caja%ROWTYPE;
BEGIN
 PERFORM fn_exigir_permiso(NEW.usuario_id,NEW.sucursal_id,'AUTORIZAR_RETIRO');
 IF NEW.compra_id IS NOT NULL THEN
  SELECT estado INTO STRICT v_estado FROM compras WHERE id=NEW.compra_id AND sucursal_id=NEW.sucursal_id FOR UPDATE;
  IF v_estado<>'RECIBIDA' THEN RAISE EXCEPTION 'Solo se pagan compras recibidas'; END IF;
  SELECT coalesce(sum(total_linea),0) INTO v_total FROM compra_detalles WHERE compra_id=NEW.compra_id;
  SELECT coalesce(sum(monto),0) INTO v_pagado FROM pagos_administrativos WHERE compra_id=NEW.compra_id;
 ELSE
  SELECT medio_desembolso,monto INTO STRICT v_estado,v_total FROM gastos_operativos WHERE id=NEW.gasto_id AND sucursal_id=NEW.sucursal_id FOR UPDATE;
  IF v_estado<>'PENDIENTE' THEN RAISE EXCEPTION 'Este gasto ya se registro pagado'; END IF;
  SELECT coalesce(sum(monto),0) INTO v_pagado FROM pagos_administrativos WHERE gasto_id=NEW.gasto_id;
 END IF;
 IF v_pagado+NEW.monto>v_total THEN RAISE EXCEPTION 'El pago supera el saldo pendiente'; END IF;
 IF NEW.medio='CAJA' THEN
  SELECT * INTO STRICT m FROM movimientos_caja WHERE id=NEW.movimiento_caja_id;
  IF m.sucursal_id<>NEW.sucursal_id OR m.usuario_id<>NEW.usuario_id OR m.monto<>NEW.monto
    OR m.tipo<>(CASE WHEN NEW.compra_id IS NOT NULL THEN 'PAGO_PROVEEDOR' ELSE 'EGRESO_GASTO_MENOR' END)
    OR m.gasto_id IS NOT NULL OR m.clave_idempotencia<>NEW.clave THEN
   RAISE EXCEPTION 'Pago y salida de caja no coinciden';
  END IF;
 END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_pago_administrativo BEFORE INSERT ON pagos_administrativos FOR EACH ROW EXECUTE FUNCTION fn_pago_administrativo();
DO $$ DECLARE t text; BEGIN
 FOREACH t IN ARRAY ARRAY['operaciones_administrativas','pagos_administrativos'] LOOP
  EXECUTE format('CREATE TRIGGER trg_inmutable BEFORE UPDATE OR DELETE ON %I FOR EACH ROW EXECUTE FUNCTION fn_inmutable()',t);
  EXECUTE format('CREATE TRIGGER trg_auditoria AFTER INSERT ON %I FOR EACH ROW EXECUTE FUNCTION fn_auditar()',t);
 END LOOP;
END $$;
