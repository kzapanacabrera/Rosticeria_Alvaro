-- Extiende la tesorería sin reclasificar documentos ni cierres históricos.
CREATE TABLE comprobantes_pago (
 id uuid PRIMARY KEY, sucursal_id bigint NOT NULL REFERENCES sucursales,
 usuario_id bigint NOT NULL, nombre varchar(120) NOT NULL,
 tipo varchar(30) NOT NULL CHECK(tipo IN ('application/pdf','image/jpeg','image/png')),
 contenido bytea NOT NULL CHECK(octet_length(contenido) BETWEEN 1 AND 5242880),
 created_at timestamptz NOT NULL DEFAULT now(),
 FOREIGN KEY(usuario_id,sucursal_id) REFERENCES usuario_sucursales
);
CREATE TABLE comprobantes_operacion (
 clave uuid PRIMARY KEY REFERENCES operaciones_administrativas(clave),
 comprobante_id uuid NOT NULL UNIQUE REFERENCES comprobantes_pago
);
CREATE TABLE tesoreria_movimientos (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 sucursal_id bigint NOT NULL REFERENCES sucursales, usuario_id bigint NOT NULL,
 clave uuid NOT NULL UNIQUE REFERENCES operaciones_administrativas(clave) DEFERRABLE INITIALLY DEFERRED,
 pago_id bigint UNIQUE REFERENCES pagos_administrativos,
 reversion_id bigint UNIQUE REFERENCES reversiones_pago_administrativo,
 reintegro_id bigint UNIQUE REFERENCES reintegros_proveedor,
 origen varchar(20) NOT NULL CHECK(origen IN ('CASH_BOX','BANK_BOX','BANK_EXTERNAL','CASH_EXTERNAL')),
 sentido varchar(7) NOT NULL CHECK(sentido IN ('SALIDA','ENTRADA')),
 monto numeric(12,2) NOT NULL CHECK(monto>0),
 fecha_operativa date NOT NULL DEFAULT (CURRENT_TIMESTAMP AT TIME ZONE 'America/La_Paz')::date,
 turno_caja_id bigint REFERENCES turnos_caja,
 created_at timestamptz NOT NULL DEFAULT now(),
 FOREIGN KEY(usuario_id,sucursal_id) REFERENCES usuario_sucursales,
 CHECK(num_nonnulls(pago_id,reversion_id,reintegro_id)=1),
 CHECK((sentido='SALIDA')=(pago_id IS NOT NULL)),
 CHECK(origen IN ('CASH_BOX','BANK_BOX') OR turno_caja_id IS NULL)
);
CREATE INDEX idx_tesoreria_pendiente ON tesoreria_movimientos(sucursal_id,fecha_operativa) WHERE turno_caja_id IS NULL AND origen IN ('CASH_BOX','BANK_BOX');
CREATE INDEX idx_tesoreria_turno ON tesoreria_movimientos(turno_caja_id);
ALTER TABLE turnos_caja ADD COLUMN efectivo_contado_apertura numeric(12,2) CHECK(efectivo_contado_apertura>=0);

CREATE FUNCTION fn_tesoreria_movimiento() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE s bigint;u bigint;v numeric;k uuid;t turnos_caja%ROWTYPE; BEGIN
 IF TG_OP='UPDATE' THEN
  IF OLD.turno_caja_id IS NOT NULL OR NEW.turno_caja_id IS NULL OR
    (to_jsonb(NEW)-'turno_caja_id') IS DISTINCT FROM (to_jsonb(OLD)-'turno_caja_id') THEN
    RAISE EXCEPTION 'El movimiento de tesoreria es inmutable'; END IF;
 ELSE
  PERFORM fn_exigir_permiso(NEW.usuario_id,NEW.sucursal_id,'AUTORIZAR_RETIRO');
  IF NEW.origen IN ('CASH_BOX','BANK_BOX') AND NEW.turno_caja_id IS NULL AND EXISTS(SELECT 1 FROM turnos_caja WHERE sucursal_id=NEW.sucursal_id AND estado='ABIERTO') THEN RAISE EXCEPTION 'Vincula el movimiento a la caja abierta'; END IF;
  IF NEW.fecha_operativa<>(CURRENT_TIMESTAMP AT TIME ZONE 'America/La_Paz')::date THEN RAISE EXCEPTION 'Fecha operativa no vigente'; END IF;
  IF NEW.pago_id IS NOT NULL THEN
   SELECT sucursal_id,usuario_id,monto,clave INTO STRICT s,u,v,k FROM pagos_administrativos WHERE id=NEW.pago_id AND medio='BANCO';
  ELSIF NEW.reversion_id IS NOT NULL THEN
   SELECT sucursal_id,usuario_id,monto,clave INTO STRICT s,u,v,k FROM reversiones_pago_administrativo WHERE id=NEW.reversion_id AND medio='BANCO';
  ELSE
   SELECT sucursal_id,usuario_id,monto,clave INTO STRICT s,u,v,k FROM reintegros_proveedor WHERE id=NEW.reintegro_id AND medio='BANCO';
  END IF;
  IF (s,u,v,k) IS DISTINCT FROM (NEW.sucursal_id,NEW.usuario_id,NEW.monto,NEW.clave) THEN RAISE EXCEPTION 'Origen y documento no coinciden'; END IF;
 END IF;
 IF NEW.turno_caja_id IS NOT NULL THEN
  SELECT * INTO STRICT t FROM turnos_caja WHERE id=NEW.turno_caja_id FOR UPDATE;
  IF t.sucursal_id<>NEW.sucursal_id OR t.estado<>'ABIERTO' OR NEW.origen NOT IN ('CASH_BOX','BANK_BOX')
    OR NEW.fecha_operativa<>(CURRENT_TIMESTAMP AT TIME ZONE 'America/La_Paz')::date
    OR (t.fecha_apertura AT TIME ZONE 'America/La_Paz')::date<>NEW.fecha_operativa THEN
   RAISE EXCEPTION 'Movimiento y caja del dia no coinciden'; END IF;
  IF TG_OP='INSERT' AND NEW.origen='CASH_BOX' AND NEW.sentido='SALIDA' AND
    NEW.monto>(SELECT monto_esperado FROM v_saldos_turno_medios WHERE turno_caja_id=t.id AND tipo_agrupacion='EFECTIVO') THEN
   RAISE EXCEPTION 'No alcanza el efectivo de la caja'; END IF;
 END IF; RETURN NEW;
END $$;
CREATE TRIGGER trg_validar BEFORE INSERT OR UPDATE ON tesoreria_movimientos FOR EACH ROW EXECUTE FUNCTION fn_tesoreria_movimiento();
CREATE TRIGGER trg_no_borrar BEFORE DELETE ON tesoreria_movimientos FOR EACH ROW EXECUTE FUNCTION fn_inmutable();
CREATE TRIGGER trg_auditoria AFTER INSERT OR UPDATE ON tesoreria_movimientos FOR EACH ROW EXECUTE FUNCTION fn_auditar();
CREATE FUNCTION fn_comprobante_operacion() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF NOT EXISTS(SELECT 1 FROM comprobantes_pago c JOIN operaciones_administrativas o ON o.clave=NEW.clave
  WHERE c.id=NEW.comprobante_id AND c.sucursal_id=o.sucursal_id AND c.usuario_id=o.usuario_id AND o.clase IN ('TESORERIA','PAGO_CORREGIR')) THEN
  RAISE EXCEPTION 'El comprobante no pertenece a esta operacion'; END IF; RETURN NEW;
END $$;
CREATE TRIGGER trg_validar BEFORE INSERT ON comprobantes_operacion FOR EACH ROW EXECUTE FUNCTION fn_comprobante_operacion();
CREATE TRIGGER trg_inmutable BEFORE UPDATE OR DELETE ON comprobantes_operacion FOR EACH ROW EXECUTE FUNCTION fn_inmutable();
CREATE TRIGGER trg_inmutable BEFORE UPDATE OR DELETE ON comprobantes_pago FOR EACH ROW EXECUTE FUNCTION fn_inmutable();

CREATE OR REPLACE VIEW v_saldos_turno_medios AS
 SELECT t.id turno_caja_id,t.sucursal_id,g.tipo_agrupacion,
 (CASE WHEN g.tipo_agrupacion='EFECTIVO' THEN t.monto_apertura ELSE 0 END
 +coalesce(p.importe,0)-coalesce(r.importe,0)
 +CASE WHEN g.tipo_agrupacion='EFECTIVO' THEN coalesce(m.importe,0) ELSE 0 END
 +coalesce(tm.importe,0))::numeric(12,2) monto_esperado
 FROM turnos_caja t CROSS JOIN (VALUES ('EFECTIVO'),('QR'),('TARJETA'),('OTRO')) g(tipo_agrupacion)
 LEFT JOIN LATERAL (SELECT sum(monto_pagado) importe FROM orden_pagos WHERE turno_caja_id=t.id AND tipo_agrupacion=g.tipo_agrupacion) p ON true
 LEFT JOIN LATERAL (SELECT sum(monto) importe FROM devoluciones_pago WHERE turno_caja_id=t.id AND tipo_agrupacion=g.tipo_agrupacion) r ON true
 LEFT JOIN LATERAL (SELECT sum(CASE WHEN tipo='INGRESO_EXTRA' THEN monto ELSE -monto END) importe FROM movimientos_caja WHERE turno_caja_id=t.id) m ON true
 LEFT JOIN LATERAL (SELECT sum(CASE WHEN sentido='ENTRADA' THEN monto ELSE -monto END) importe FROM tesoreria_movimientos
  WHERE turno_caja_id=t.id AND origen=CASE g.tipo_agrupacion WHEN 'EFECTIVO' THEN 'CASH_BOX' WHEN 'QR' THEN 'BANK_BOX' ELSE '' END) tm ON true;

CREATE FUNCTION fn_no_omitir_tesoreria_abierta() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF NEW.medio='REGISTRO' AND EXISTS(SELECT 1 FROM tesoreria_movimientos m LEFT JOIN turnos_caja t ON t.id=m.turno_caja_id
  WHERE m.pago_id=NEW.pago_id AND m.origen IN ('CASH_BOX','BANK_BOX') AND (m.turno_caja_id IS NULL OR t.estado='ABIERTO')) THEN
  RAISE EXCEPTION 'Recupera el dinero en su origen o registra la recuperacion externa; no omitas el movimiento de caja'; END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_no_omitir_tesoreria BEFORE INSERT ON reversiones_pago_administrativo FOR EACH ROW EXECUTE FUNCTION fn_no_omitir_tesoreria_abierta();

-- El archivo de versiones es metadato: las recetas publicadas siguen inmutables.
CREATE TABLE recetas_archivadas (
 receta_id bigint PRIMARY KEY REFERENCES recetas, usuario_id bigint NOT NULL REFERENCES usuarios,
 created_at timestamptz NOT NULL DEFAULT now()
);
CREATE FUNCTION fn_archivar_receta() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF EXISTS(SELECT 1 FROM recetas WHERE id=NEW.receta_id AND estado<>'RETIRADA') THEN RAISE EXCEPTION 'Reemplaza la receta en uso antes de eliminarla'; END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_validar BEFORE INSERT ON recetas_archivadas FOR EACH ROW EXECUTE FUNCTION fn_archivar_receta();
CREATE TRIGGER trg_inmutable BEFORE UPDATE OR DELETE ON recetas_archivadas FOR EACH ROW EXECUTE FUNCTION fn_inmutable();
CREATE TRIGGER trg_auditoria AFTER INSERT ON recetas_archivadas FOR EACH ROW EXECUTE FUNCTION fn_auditar();
