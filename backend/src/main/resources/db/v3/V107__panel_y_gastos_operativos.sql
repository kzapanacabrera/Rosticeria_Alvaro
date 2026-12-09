-- Evolución incremental: no altera ventas, costos ni documentos históricos.
ALTER TABLE gastos_operativos ADD COLUMN clave_operacion uuid UNIQUE;
CREATE INDEX idx_compras_recepcion_panel ON compras(sucursal_id,fecha_recepcion) WHERE estado='RECIBIDA';
CREATE INDEX idx_pagos_sucursal_fecha_panel ON orden_pagos(sucursal_id,created_at);
CREATE INDEX idx_devoluciones_sucursal_fecha_panel ON devoluciones_pago(sucursal_id,created_at);
CREATE INDEX idx_consumos_sucursal_fecha_panel ON orden_consumos(sucursal_id,created_at);
CREATE INDEX idx_turnos_cierre_panel ON turnos_caja(sucursal_id,fecha_cierre) WHERE estado<>'ABIERTO';
