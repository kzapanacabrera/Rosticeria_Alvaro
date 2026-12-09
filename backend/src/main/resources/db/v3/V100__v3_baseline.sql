-- Snapshot V3 aprobado. Instalacion inicial Flyway; V1 antigua permanece sin modificar.
CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- 1. ORGANIZACION Y ACCESO. Un usuario puede trabajar en varias sucursales.
CREATE TABLE empresa (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 razon_social varchar(150) NOT NULL, nombre_comercial varchar(150) NOT NULL,
 nit_ci varchar(30) NOT NULL UNIQUE, direccion_legal varchar(250) NOT NULL,
 telefono varchar(30), moneda_iso char(3) NOT NULL DEFAULT 'BOB',
 moneda_simbolo varchar(10) NOT NULL DEFAULT 'Bs', activo boolean NOT NULL DEFAULT true,
 created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE sucursales (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 empresa_id bigint NOT NULL REFERENCES empresa ON DELETE RESTRICT,
 codigo varchar(20) NOT NULL, nombre varchar(100) NOT NULL, direccion varchar(250) NOT NULL,
 telefono varchar(30), zona_horaria text NOT NULL DEFAULT 'America/La_Paz',
 es_matriz boolean NOT NULL DEFAULT false, activa boolean NOT NULL DEFAULT true,
 created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(empresa_id,codigo)
);
CREATE UNIQUE INDEX uq_matriz_empresa ON sucursales(empresa_id) WHERE es_matriz;
CREATE TABLE roles (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, codigo varchar(30) NOT NULL UNIQUE,
 nombre varchar(100) NOT NULL, descripcion text
);
CREATE TABLE permisos (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, codigo varchar(60) NOT NULL UNIQUE,
 modulo varchar(50) NOT NULL, descripcion text NOT NULL
);
CREATE TABLE rol_permisos (
 rol_id bigint NOT NULL REFERENCES roles ON DELETE RESTRICT,
 permiso_id bigint NOT NULL REFERENCES permisos ON DELETE RESTRICT,
 PRIMARY KEY(rol_id,permiso_id)
);
CREATE TABLE usuarios (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, nombre_completo varchar(150) NOT NULL,
 usuario varchar(50) NOT NULL, clave_hash text NOT NULL CHECK(length(clave_hash)>=50),
 email varchar(150), telefono varchar(30), activo boolean NOT NULL DEFAULT true,
 ultimo_acceso timestamptz, created_at timestamptz NOT NULL DEFAULT now(),
 updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uq_usuario_normalizado ON usuarios(lower(usuario));
CREATE TABLE usuario_sucursales (
 usuario_id bigint NOT NULL REFERENCES usuarios ON DELETE RESTRICT,
 sucursal_id bigint NOT NULL REFERENCES sucursales ON DELETE RESTRICT,
 rol_id bigint NOT NULL REFERENCES roles ON DELETE RESTRICT,
 activo boolean NOT NULL DEFAULT true, PRIMARY KEY(usuario_id,sucursal_id)
);
CREATE INDEX idx_usuario_sucursales_sucursal ON usuario_sucursales(sucursal_id);

-- 2. CATALOGOS, UNIDADES Y RECETAS VERSIONADAS.
CREATE TABLE unidades_medida (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, codigo varchar(20) NOT NULL UNIQUE,
 nombre varchar(50) NOT NULL, simbolo varchar(10) NOT NULL,
 permite_decimales boolean NOT NULL DEFAULT true
);
CREATE TABLE categorias_insumo (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, nombre varchar(100) NOT NULL UNIQUE,
 descripcion text
);
CREATE TABLE proveedores (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, razon_social varchar(150) NOT NULL,
 nit_ci varchar(30) NOT NULL UNIQUE, contacto varchar(100), telefono varchar(30),
 direccion varchar(250), email varchar(150), activo boolean NOT NULL DEFAULT true
);
CREATE TABLE insumos (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 categoria_id bigint NOT NULL REFERENCES categorias_insumo ON DELETE RESTRICT,
 unidad_medida_id bigint NOT NULL REFERENCES unidades_medida ON DELETE RESTRICT,
 codigo varchar(40) NOT NULL UNIQUE, nombre varchar(150) NOT NULL, descripcion text,
 naturaleza varchar(20) NOT NULL CHECK(naturaleza IN ('CRUDO','ELABORADO','ENVASE','BEBIDA')),
 controla_tandas boolean NOT NULL DEFAULT false,
 activo boolean NOT NULL DEFAULT true,
 CHECK(NOT controla_tandas OR naturaleza='ELABORADO'),
 created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now()
);
-- Ejemplo: docena de pollos factor=12; saco de papa de 50 kg factor=50.
-- No se asume cuanto pesa un quintal: registrar el factor real de la compra.
CREATE TABLE insumo_presentaciones (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 insumo_id bigint NOT NULL REFERENCES insumos ON DELETE RESTRICT,
 nombre varchar(100) NOT NULL,
 unidad_compra_id bigint NOT NULL REFERENCES unidades_medida ON DELETE RESTRICT,
 factor_a_unidad_base numeric(16,6) NOT NULL CHECK(factor_a_unidad_base>0),
 UNIQUE(insumo_id,nombre), UNIQUE(id,insumo_id)
);
CREATE TABLE inventario_sucursal (
 sucursal_id bigint NOT NULL REFERENCES sucursales ON DELETE RESTRICT,
 insumo_id bigint NOT NULL REFERENCES insumos ON DELETE RESTRICT,
 stock_actual numeric(16,6) NOT NULL DEFAULT 0 CHECK(stock_actual>=0),
 costo_unitario_promedio numeric(16,6) NOT NULL DEFAULT 0 CHECK(costo_unitario_promedio>=0),
 stock_minimo_alerta numeric(16,6) NOT NULL DEFAULT 0 CHECK(stock_minimo_alerta>=0),
 ubicacion_almacen varchar(100), updated_at timestamptz NOT NULL DEFAULT now(),
 PRIMARY KEY(sucursal_id,insumo_id)
);
CREATE TABLE categorias_producto (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, codigo varchar(30) NOT NULL UNIQUE,
 nombre varchar(100) NOT NULL, orden_menu int NOT NULL DEFAULT 0, activo boolean NOT NULL DEFAULT true
);
CREATE TABLE productos (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 categoria_id bigint NOT NULL REFERENCES categorias_producto ON DELETE RESTRICT,
 codigo varchar(40) NOT NULL UNIQUE, nombre varchar(150) NOT NULL, descripcion text,
 imagen_url text, es_combo boolean NOT NULL DEFAULT false,
 permite_descuento boolean NOT NULL DEFAULT true, activo boolean NOT NULL DEFAULT true,
 created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE productos_sucursal (
 sucursal_id bigint NOT NULL REFERENCES sucursales ON DELETE RESTRICT,
 producto_id bigint NOT NULL REFERENCES productos ON DELETE RESTRICT,
 precio_venta numeric(12,2) NOT NULL CHECK(precio_venta>=0), activo boolean NOT NULL DEFAULT true,
 PRIMARY KEY(sucursal_id,producto_id), updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE recetas (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 producto_id bigint NOT NULL REFERENCES productos ON DELETE RESTRICT,
 version int NOT NULL CHECK(version>0), estado varchar(15) NOT NULL DEFAULT 'BORRADOR'
 CHECK(estado IN ('BORRADOR','PUBLICADA','RETIRADA')),
 descripcion text, created_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(producto_id,version), UNIQUE(id,producto_id)
);
CREATE UNIQUE INDEX uq_receta_publicada ON recetas(producto_id) WHERE estado='PUBLICADA';
CREATE TABLE recetas_escandallo (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 receta_id bigint NOT NULL REFERENCES recetas ON DELETE RESTRICT,
 insumo_id bigint NOT NULL REFERENCES insumos ON DELETE RESTRICT,
 cantidad_neta numeric(16,6) NOT NULL CHECK(cantidad_neta>0),
 porcentaje_merma_esperada numeric(5,2) NOT NULL DEFAULT 0
 CHECK(porcentaje_merma_esperada>=0 AND porcentaje_merma_esperada<100),
 cantidad_bruta numeric(16,6) GENERATED ALWAYS AS
 (round(cantidad_neta/(1-porcentaje_merma_esperada/100),6)) STORED,
 aplica_modalidad varchar(15) NOT NULL DEFAULT 'TODAS'
 CHECK(aplica_modalidad IN ('TODAS','SALON','PARA_LLEVAR')),
 UNIQUE(receta_id,insumo_id,aplica_modalidad)
);
-- Las recetas de venta usan POLLO COCIDO, no el crudo ya consumido en produccion.
CREATE TABLE modificadores (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, nombre varchar(100) NOT NULL,
 activo boolean NOT NULL DEFAULT true
);
CREATE TABLE producto_modificadores (
 producto_id bigint NOT NULL REFERENCES productos ON DELETE RESTRICT,
 modificador_id bigint NOT NULL REFERENCES modificadores ON DELETE RESTRICT,
 PRIMARY KEY(producto_id,modificador_id)
);
CREATE TABLE modificador_insumos (
 modificador_id bigint NOT NULL REFERENCES modificadores ON DELETE RESTRICT,
 insumo_id bigint NOT NULL REFERENCES insumos ON DELETE RESTRICT,
 cantidad_delta numeric(16,6) NOT NULL CHECK(cantidad_delta<>0),
 PRIMARY KEY(modificador_id,insumo_id)
);

-- 3. COMPRAS. Se conserva presentacion y factor aplicado aunque el catalogo cambie.
CREATE TABLE compras (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 sucursal_id bigint NOT NULL REFERENCES sucursales ON DELETE RESTRICT,
 proveedor_id bigint NOT NULL REFERENCES proveedores ON DELETE RESTRICT,
 usuario_id bigint NOT NULL, documento_proveedor varchar(100) NOT NULL,
 fecha_documento date NOT NULL, fecha_recepcion timestamptz,
 estado varchar(15) NOT NULL DEFAULT 'BORRADOR' CHECK(estado IN ('BORRADOR','RECIBIDA')),
 observaciones text, created_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(id,sucursal_id), UNIQUE(proveedor_id,documento_proveedor),
 FOREIGN KEY(usuario_id,sucursal_id) REFERENCES usuario_sucursales ON DELETE RESTRICT,
 CHECK((estado='RECIBIDA')=(fecha_recepcion IS NOT NULL))
);
CREATE TABLE compra_detalles (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 compra_id bigint NOT NULL, sucursal_id bigint NOT NULL,
 insumo_id bigint NOT NULL REFERENCES insumos ON DELETE RESTRICT,
 presentacion_id bigint NOT NULL, presentacion_nombre varchar(100) NOT NULL,
 cantidad_compra numeric(16,6) NOT NULL CHECK(cantidad_compra>0),
 factor_a_unidad_base numeric(16,6) NOT NULL CHECK(factor_a_unidad_base>0),
 precio_unitario_compra numeric(16,6) NOT NULL CHECK(precio_unitario_compra>=0),
 cantidad_base numeric(16,6) GENERATED ALWAYS AS (round(cantidad_compra*factor_a_unidad_base,6)) STORED,
 total_linea numeric(12,2) GENERATED ALWAYS AS (round(cantidad_compra*precio_unitario_compra,2)) STORED,
 UNIQUE(id,sucursal_id,insumo_id), CHECK(round(cantidad_compra*factor_a_unidad_base,6)>0),
 FOREIGN KEY(compra_id,sucursal_id) REFERENCES compras(id,sucursal_id) ON DELETE RESTRICT,
 FOREIGN KEY(presentacion_id,insumo_id) REFERENCES insumo_presentaciones(id,insumo_id) ON DELETE RESTRICT
);

-- 4. SALON, CAJA Y VENTAS. Preparacion y cobro son estados distintos.
CREATE TABLE mesas (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 sucursal_id bigint NOT NULL REFERENCES sucursales ON DELETE RESTRICT,
 numero_mesa varchar(20) NOT NULL, sector_ambiente varchar(50) NOT NULL DEFAULT 'SALON_PRINCIPAL',
 capacidad_personas int NOT NULL CHECK(capacidad_personas>0),
 estado varchar(20) NOT NULL DEFAULT 'LIBRE' CHECK(estado IN ('LIBRE','OCUPADA','CUENTA_SOLICITADA','EN_LIMPIEZA')),
 posicion_x numeric(10,2), posicion_y numeric(10,2), activa boolean NOT NULL DEFAULT true,
 UNIQUE(sucursal_id,numero_mesa), UNIQUE(id,sucursal_id)
);
CREATE TABLE cajas (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 sucursal_id bigint NOT NULL REFERENCES sucursales ON DELETE RESTRICT,
 codigo varchar(20) NOT NULL, nombre varchar(100) NOT NULL, activa boolean NOT NULL DEFAULT true,
 UNIQUE(sucursal_id,codigo), UNIQUE(id,sucursal_id)
);
CREATE TABLE turnos_caja (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, sucursal_id bigint NOT NULL,
 caja_id bigint NOT NULL, usuario_id bigint NOT NULL,
 fecha_apertura timestamptz NOT NULL DEFAULT now(), monto_apertura numeric(12,2) NOT NULL CHECK(monto_apertura>=0),
 estado varchar(15) NOT NULL DEFAULT 'ABIERTO' CHECK(estado IN ('ABIERTO','CERRADO','AUDITADO')),
 fecha_cierre timestamptz, usuario_cerro_id bigint, usuario_audito_id bigint, fecha_auditoria timestamptz,
 observaciones_cierre text, UNIQUE(id,sucursal_id),
 FOREIGN KEY(caja_id,sucursal_id) REFERENCES cajas(id,sucursal_id) ON DELETE RESTRICT,
 FOREIGN KEY(usuario_id,sucursal_id) REFERENCES usuario_sucursales ON DELETE RESTRICT,
 FOREIGN KEY(usuario_cerro_id,sucursal_id) REFERENCES usuario_sucursales ON DELETE RESTRICT,
 FOREIGN KEY(usuario_audito_id,sucursal_id) REFERENCES usuario_sucursales ON DELETE RESTRICT,
 CHECK(fecha_cierre IS NULL OR fecha_cierre>=fecha_apertura),
 CHECK(fecha_auditoria IS NULL OR fecha_auditoria>=fecha_cierre),
 CHECK((estado='ABIERTO' AND fecha_cierre IS NULL AND usuario_cerro_id IS NULL)
 OR (estado IN ('CERRADO','AUDITADO') AND fecha_cierre IS NOT NULL AND usuario_cerro_id IS NOT NULL)),
 CHECK((estado='AUDITADO')=(fecha_auditoria IS NOT NULL AND usuario_audito_id IS NOT NULL)),
 CHECK(estado<>'AUDITADO' OR usuario_audito_id<>usuario_id)
);
CREATE UNIQUE INDEX uq_caja_turno_abierto ON turnos_caja(caja_id) WHERE estado='ABIERTO';
CREATE UNIQUE INDEX uq_usuario_turno_abierto ON turnos_caja(usuario_id) WHERE estado='ABIERTO';
CREATE TABLE canales_venta (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, codigo varchar(30) NOT NULL UNIQUE,
 nombre varchar(100) NOT NULL, es_delivery boolean NOT NULL DEFAULT false,
 porcentaje_comision numeric(5,2) NOT NULL DEFAULT 0 CHECK(porcentaje_comision BETWEEN 0 AND 100),
 activo boolean NOT NULL DEFAULT true
);
CREATE TABLE formas_pago (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, codigo varchar(30) NOT NULL UNIQUE,
 nombre varchar(100) NOT NULL,
 tipo_agrupacion varchar(10) NOT NULL CHECK(tipo_agrupacion IN ('EFECTIVO','QR','TARJETA','OTRO')),
 activo boolean NOT NULL DEFAULT true
);
CREATE TABLE clientes (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, nit_ci varchar(30) UNIQUE,
 razon_social varchar(150) NOT NULL, telefono varchar(30), direccion varchar(250), email varchar(150),
 created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE ordenes (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 sucursal_id bigint NOT NULL REFERENCES sucursales ON DELETE RESTRICT,
 canal_venta_id bigint NOT NULL REFERENCES canales_venta ON DELETE RESTRICT,
 cliente_id bigint REFERENCES clientes ON DELETE RESTRICT,
 cliente_nombre_aplicado varchar(150) NOT NULL DEFAULT 'Consumidor final', cliente_nit_aplicado varchar(30),
 usuario_cajero_id bigint NOT NULL, mesa_id bigint,
 numero_comanda varchar(40) NOT NULL,
 modalidad varchar(15) NOT NULL CHECK(modalidad IN ('SALON','PARA_LLEVAR')),
 estado_comanda varchar(25) NOT NULL DEFAULT 'PENDIENTE'
 CHECK(estado_comanda IN ('PENDIENTE','EN_PREPARACION','LISTO_PARA_ENTREGA','ENTREGADO','CANCELADO')),
 estado_cuenta varchar(15) NOT NULL DEFAULT 'ABIERTA' CHECK(estado_cuenta IN ('ABIERTA','CERRADA','CANCELADA')),
 porcentaje_comision_aplicado numeric(5,2) NOT NULL DEFAULT 0 CHECK(porcentaje_comision_aplicado BETWEEN 0 AND 100),
 descuento numeric(12,2) NOT NULL DEFAULT 0 CHECK(descuento>=0),
 usuario_autorizo_descuento_id bigint,
 motivo_cancelacion text, usuario_cancelo_id bigint, fecha_cancelacion timestamptz,
 notas_cliente_comanda text, fecha_despachado timestamptz,
 created_at timestamptz NOT NULL DEFAULT now(), updated_at timestamptz NOT NULL DEFAULT now(),
 version bigint NOT NULL DEFAULT 0,
 UNIQUE(id,sucursal_id), UNIQUE(sucursal_id,numero_comanda),
 FOREIGN KEY(usuario_cajero_id,sucursal_id) REFERENCES usuario_sucursales ON DELETE RESTRICT,
 FOREIGN KEY(usuario_autorizo_descuento_id,sucursal_id) REFERENCES usuario_sucursales ON DELETE RESTRICT,
 FOREIGN KEY(usuario_cancelo_id,sucursal_id) REFERENCES usuario_sucursales ON DELETE RESTRICT,
 FOREIGN KEY(mesa_id,sucursal_id) REFERENCES mesas(id,sucursal_id) ON DELETE RESTRICT,
 CHECK(mesa_id IS NULL OR modalidad='SALON'),
 CHECK(descuento=0 OR usuario_autorizo_descuento_id IS NOT NULL),
 CHECK((estado_cuenta='CANCELADA')=(estado_comanda='CANCELADO')),
 CHECK(estado_cuenta<>'CANCELADA' OR (nullif(btrim(motivo_cancelacion),'') IS NOT NULL
 AND usuario_cancelo_id IS NOT NULL AND fecha_cancelacion IS NOT NULL))
);
CREATE UNIQUE INDEX uq_mesa_cuenta_abierta ON ordenes(mesa_id) WHERE mesa_id IS NOT NULL AND estado_cuenta='ABIERTA';
CREATE TABLE orden_detalles (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, orden_id bigint NOT NULL, sucursal_id bigint NOT NULL,
 producto_id bigint NOT NULL, receta_id bigint NOT NULL,
 producto_nombre_aplicado varchar(150) NOT NULL,
 cantidad numeric(16,6) NOT NULL CHECK(cantidad>0),
 precio_unitario numeric(12,2) NOT NULL CHECK(precio_unitario>=0),
 descuento numeric(12,2) NOT NULL DEFAULT 0 CHECK(descuento>=0),
 usuario_autorizo_descuento_id bigint,
 subtotal numeric(12,2) GENERATED ALWAYS AS (round(cantidad*precio_unitario,2)) STORED,
 total_linea numeric(12,2) GENERATED ALWAYS AS (round(cantidad*precio_unitario,2)-descuento) STORED,
 notas_especiales text, created_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(id,sucursal_id),
 FOREIGN KEY(orden_id,sucursal_id) REFERENCES ordenes(id,sucursal_id) ON DELETE RESTRICT,
 FOREIGN KEY(sucursal_id,producto_id) REFERENCES productos_sucursal ON DELETE RESTRICT,
 FOREIGN KEY(receta_id,producto_id) REFERENCES recetas(id,producto_id) ON DELETE RESTRICT,
 FOREIGN KEY(usuario_autorizo_descuento_id,sucursal_id) REFERENCES usuario_sucursales ON DELETE RESTRICT,
 CHECK(descuento<=round(cantidad*precio_unitario,2)),
 CHECK(descuento=0 OR usuario_autorizo_descuento_id IS NOT NULL)
);
CREATE INDEX idx_detalles_orden ON orden_detalles(orden_id);
CREATE TABLE orden_detalle_modificadores (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 orden_detalle_id bigint NOT NULL REFERENCES orden_detalles ON DELETE RESTRICT,
 modificador_id bigint NOT NULL REFERENCES modificadores ON DELETE RESTRICT,
 nombre_aplicado varchar(100) NOT NULL, precio_adicional_aplicado numeric(12,2) NOT NULL DEFAULT 0,
 UNIQUE(orden_detalle_id,modificador_id)
);
-- El precio_unitario de la linea YA incluye los extras; no sumarlos dos veces.
CREATE TABLE orden_pagos (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, orden_id bigint NOT NULL,
 sucursal_id bigint NOT NULL, turno_caja_id bigint NOT NULL,
 forma_pago_id bigint NOT NULL REFERENCES formas_pago ON DELETE RESTRICT,
 usuario_id bigint NOT NULL, clave_idempotencia uuid NOT NULL UNIQUE,
 tipo_agrupacion varchar(10) NOT NULL CHECK(tipo_agrupacion IN ('EFECTIVO','QR','TARJETA','OTRO')),
 monto_pagado numeric(12,2) NOT NULL CHECK(monto_pagado>0),
 monto_recibido numeric(12,2) NOT NULL CHECK(monto_recibido>=monto_pagado),
 cambio_devuelto numeric(12,2) GENERATED ALWAYS AS (monto_recibido-monto_pagado) STORED,
 referencia_transaccion varchar(120), created_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(id,sucursal_id),
 FOREIGN KEY(orden_id,sucursal_id) REFERENCES ordenes(id,sucursal_id) ON DELETE RESTRICT,
 FOREIGN KEY(turno_caja_id,sucursal_id) REFERENCES turnos_caja(id,sucursal_id) ON DELETE RESTRICT,
 FOREIGN KEY(usuario_id,sucursal_id) REFERENCES usuario_sucursales ON DELETE RESTRICT,
 CHECK(tipo_agrupacion='EFECTIVO' OR monto_recibido=monto_pagado)
);
CREATE UNIQUE INDEX uq_referencia_pago ON orden_pagos(forma_pago_id,referencia_transaccion)
 WHERE referencia_transaccion IS NOT NULL;
CREATE INDEX idx_pagos_orden ON orden_pagos(orden_id);
CREATE INDEX idx_pagos_turno ON orden_pagos(turno_caja_id,tipo_agrupacion);
CREATE TABLE devoluciones_pago (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, pago_id bigint NOT NULL,
 sucursal_id bigint NOT NULL, turno_caja_id bigint NOT NULL, usuario_id bigint NOT NULL,
 usuario_autorizo_id bigint NOT NULL, monto numeric(12,2) NOT NULL CHECK(monto>0),
 forma_pago_id bigint NOT NULL REFERENCES formas_pago ON DELETE RESTRICT,
 tipo_agrupacion varchar(10) NOT NULL CHECK(tipo_agrupacion IN ('EFECTIVO','QR','TARJETA','OTRO')),
 motivo text NOT NULL CHECK(length(btrim(motivo))>0), referencia_transaccion varchar(120),
 clave_idempotencia uuid NOT NULL UNIQUE, created_at timestamptz NOT NULL DEFAULT now(),
 FOREIGN KEY(pago_id,sucursal_id) REFERENCES orden_pagos(id,sucursal_id) ON DELETE RESTRICT,
 FOREIGN KEY(turno_caja_id,sucursal_id) REFERENCES turnos_caja(id,sucursal_id) ON DELETE RESTRICT,
 FOREIGN KEY(usuario_id,sucursal_id) REFERENCES usuario_sucursales ON DELETE RESTRICT,
 FOREIGN KEY(usuario_autorizo_id,sucursal_id) REFERENCES usuario_sucursales ON DELETE RESTRICT
);
CREATE INDEX idx_devoluciones_pago ON devoluciones_pago(pago_id);
CREATE INDEX idx_devoluciones_turno ON devoluciones_pago(turno_caja_id,tipo_agrupacion);

-- 5. GASTOS Y ARQUEO POR MEDIO, SIN COMPENSAR DIFERENCIAS.
CREATE TABLE categorias_gasto (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, codigo varchar(30) NOT NULL UNIQUE,
 nombre varchar(100) NOT NULL
);
CREATE TABLE gastos_operativos (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 sucursal_id bigint NOT NULL REFERENCES sucursales ON DELETE RESTRICT,
 categoria_id bigint NOT NULL REFERENCES categorias_gasto ON DELETE RESTRICT,
 usuario_id bigint NOT NULL, usuario_autorizo_id bigint NOT NULL,
 fecha_devengo date NOT NULL, concepto text NOT NULL, monto numeric(12,2) NOT NULL CHECK(monto>0),
 comprobante text, medio_desembolso varchar(15) NOT NULL CHECK(medio_desembolso IN ('CAJA','BANCO','PENDIENTE')),
 UNIQUE(id,sucursal_id),
 FOREIGN KEY(usuario_id,sucursal_id) REFERENCES usuario_sucursales ON DELETE RESTRICT,
 FOREIGN KEY(usuario_autorizo_id,sucursal_id) REFERENCES usuario_sucursales ON DELETE RESTRICT
);
CREATE TABLE movimientos_caja (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, turno_caja_id bigint NOT NULL, sucursal_id bigint NOT NULL,
 usuario_id bigint NOT NULL, usuario_autorizo_id bigint,
 tipo varchar(25) NOT NULL CHECK(tipo IN ('INGRESO_EXTRA','EGRESO_GASTO_MENOR','EGRESO_ADELANTO','RETIRO_PROPIETARIO')),
 monto numeric(12,2) NOT NULL CHECK(monto>0), concepto text NOT NULL,
 beneficiario varchar(150), comprobante_adjunto text, gasto_id bigint UNIQUE,
 clave_idempotencia uuid NOT NULL UNIQUE, created_at timestamptz NOT NULL DEFAULT now(),
 FOREIGN KEY(turno_caja_id,sucursal_id) REFERENCES turnos_caja(id,sucursal_id) ON DELETE RESTRICT,
 FOREIGN KEY(usuario_id,sucursal_id) REFERENCES usuario_sucursales ON DELETE RESTRICT,
 FOREIGN KEY(usuario_autorizo_id,sucursal_id) REFERENCES usuario_sucursales ON DELETE RESTRICT,
 FOREIGN KEY(gasto_id,sucursal_id) REFERENCES gastos_operativos(id,sucursal_id) ON DELETE RESTRICT,
 CHECK(tipo='INGRESO_EXTRA' OR usuario_autorizo_id IS NOT NULL),
 CHECK(gasto_id IS NULL OR tipo='EGRESO_GASTO_MENOR')
);
CREATE INDEX idx_movimientos_caja_turno ON movimientos_caja(turno_caja_id);
CREATE TABLE arqueos_medios_pago (
 turno_caja_id bigint NOT NULL REFERENCES turnos_caja ON DELETE RESTRICT,
 tipo_agrupacion varchar(10) NOT NULL CHECK(tipo_agrupacion IN ('EFECTIVO','QR','TARJETA','OTRO')),
 monto_declarado numeric(12,2) NOT NULL CHECK(monto_declarado>=0),
 monto_esperado numeric(12,2),
 diferencia numeric(12,2) GENERATED ALWAYS AS (monto_declarado-monto_esperado) STORED,
 declarado_at timestamptz NOT NULL DEFAULT now(), PRIMARY KEY(turno_caja_id,tipo_agrupacion)
);

-- 6. PRODUCCION, CONSUMO HISTORICO Y KARDEX.
CREATE TABLE tandas_spiedo (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 sucursal_id bigint NOT NULL REFERENCES sucursales ON DELETE RESTRICT,
 usuario_spiedero_id bigint NOT NULL, insumo_pollo_crudo_id bigint NOT NULL REFERENCES insumos ON DELETE RESTRICT,
 insumo_pollo_cocido_id bigint NOT NULL REFERENCES insumos ON DELETE RESTRICT,
 numero_tanda varchar(40) NOT NULL, horno_identificador varchar(60) NOT NULL,
 espadas_cargadas int NOT NULL CHECK(espadas_cargadas>0), pollos_por_espada int NOT NULL CHECK(pollos_por_espada>0),
 total_pollos_crudos_cargados numeric(16,6) NOT NULL CHECK(total_pollos_crudos_cargados>0),
 pollos_listos_para_venta numeric(16,6) NOT NULL DEFAULT 0 CHECK(pollos_listos_para_venta>=0),
 pollos_vendidos numeric(16,6) NOT NULL DEFAULT 0 CHECK(pollos_vendidos>=0),
 pollos_mermados numeric(16,6) NOT NULL DEFAULT 0 CHECK(pollos_mermados>=0),
 estado varchar(20) NOT NULL DEFAULT 'BORRADOR' CHECK(estado IN ('BORRADOR','EN_FUEGO','LISTO_DESPACHO','CERRADO')),
 hora_inicio_fuego timestamptz, hora_estimada_salida timestamptz, hora_real_finalizado timestamptz,
 temperatura_inicial_horno_c numeric(5,2), observaciones text,
 UNIQUE(id,sucursal_id), UNIQUE(id,sucursal_id,insumo_pollo_cocido_id), UNIQUE(sucursal_id,numero_tanda),
 FOREIGN KEY(usuario_spiedero_id,sucursal_id) REFERENCES usuario_sucursales ON DELETE RESTRICT,
 CHECK(insumo_pollo_crudo_id<>insumo_pollo_cocido_id),
 CHECK(pollos_listos_para_venta<=total_pollos_crudos_cargados),
 CHECK(pollos_vendidos+pollos_mermados<=pollos_listos_para_venta),
 CHECK(hora_real_finalizado IS NULL OR hora_real_finalizado>=hora_inicio_fuego)
);
CREATE TABLE tanda_consumos (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, tanda_id bigint NOT NULL, sucursal_id bigint NOT NULL,
 insumo_id bigint NOT NULL REFERENCES insumos ON DELETE RESTRICT,
 cantidad numeric(16,6) NOT NULL CHECK(cantidad>0), costo_unitario_aplicado numeric(16,6) NOT NULL DEFAULT 0 CHECK(costo_unitario_aplicado>=0),
 UNIQUE(tanda_id,insumo_id), UNIQUE(id,sucursal_id,insumo_id),
 FOREIGN KEY(tanda_id,sucursal_id) REFERENCES tandas_spiedo(id,sucursal_id) ON DELETE RESTRICT
);
CREATE TABLE orden_consumos (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, orden_detalle_id bigint NOT NULL, sucursal_id bigint NOT NULL,
 insumo_id bigint NOT NULL REFERENCES insumos ON DELETE RESTRICT,
 usuario_id bigint NOT NULL, cantidad numeric(16,6) NOT NULL CHECK(cantidad>0),
 costo_unitario_aplicado numeric(16,6) NOT NULL CHECK(costo_unitario_aplicado>=0),
 costo_total numeric(16,6) GENERATED ALWAYS AS (round(cantidad*costo_unitario_aplicado,6)) STORED,
 origen varchar(15) NOT NULL CHECK(origen IN ('RECETA','MODIFICADOR','AJUSTE')),
 motivo text, created_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(id,sucursal_id,insumo_id),
 FOREIGN KEY(orden_detalle_id,sucursal_id) REFERENCES orden_detalles(id,sucursal_id) ON DELETE RESTRICT,
 FOREIGN KEY(usuario_id,sucursal_id) REFERENCES usuario_sucursales ON DELETE RESTRICT,
 CHECK(origen<>'AJUSTE' OR nullif(btrim(motivo),'') IS NOT NULL)
);
CREATE INDEX idx_consumos_detalle ON orden_consumos(orden_detalle_id);
-- M:N: cada consumo de pollo cocido puede despacharse desde varias tandas.
CREATE TABLE tanda_despachos (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, consumo_id bigint NOT NULL,
 tanda_id bigint NOT NULL, sucursal_id bigint NOT NULL, insumo_id bigint NOT NULL,
 cantidad numeric(16,6) NOT NULL CHECK(cantidad>0), created_at timestamptz NOT NULL DEFAULT now(),
 UNIQUE(consumo_id,tanda_id),
 FOREIGN KEY(consumo_id,sucursal_id,insumo_id) REFERENCES orden_consumos(id,sucursal_id,insumo_id) ON DELETE RESTRICT,
 FOREIGN KEY(tanda_id,sucursal_id,insumo_id) REFERENCES tandas_spiedo(id,sucursal_id,insumo_pollo_cocido_id) ON DELETE RESTRICT
);
CREATE TABLE tipos_merma (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, codigo varchar(40) NOT NULL UNIQUE,
 nombre varchar(120) NOT NULL, es_evitable boolean NOT NULL
);
CREATE TABLE registro_mermas (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 sucursal_id bigint NOT NULL REFERENCES sucursales ON DELETE RESTRICT,
 usuario_id bigint NOT NULL, insumo_id bigint NOT NULL REFERENCES insumos ON DELETE RESTRICT,
 tipo_merma_id bigint NOT NULL REFERENCES tipos_merma ON DELETE RESTRICT,
 tanda_spiedo_id bigint, orden_cancelada_id bigint,
 cantidad numeric(16,6) NOT NULL CHECK(cantidad>0), costo_unitario numeric(16,6) NOT NULL CHECK(costo_unitario>=0),
 costo_total_perdida numeric(16,6) GENERATED ALWAYS AS (round(cantidad*costo_unitario,6)) STORED,
 tratamiento_stock varchar(20) NOT NULL CHECK(tratamiento_stock IN ('DESCONTAR','YA_CONSUMIDO')),
 observacion_motivo text NOT NULL CHECK(length(btrim(observacion_motivo))>0),
 created_at timestamptz NOT NULL DEFAULT now(), UNIQUE(id,sucursal_id,insumo_id),
 FOREIGN KEY(usuario_id,sucursal_id) REFERENCES usuario_sucursales ON DELETE RESTRICT,
 FOREIGN KEY(tanda_spiedo_id,sucursal_id,insumo_id) REFERENCES tandas_spiedo(id,sucursal_id,insumo_pollo_cocido_id) ON DELETE RESTRICT,
 FOREIGN KEY(orden_cancelada_id,sucursal_id) REFERENCES ordenes(id,sucursal_id) ON DELETE RESTRICT,
 CHECK(tratamiento_stock<>'YA_CONSUMIDO' OR orden_cancelada_id IS NOT NULL)
);
CREATE TABLE movimientos_inventario (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, sucursal_id bigint NOT NULL,
 insumo_id bigint NOT NULL, usuario_id bigint NOT NULL,
 tipo_movimiento varchar(25) NOT NULL CHECK(tipo_movimiento IN
 ('APERTURA','COMPRA_PROVEEDOR','CONSUMO_PRODUCCION','SALIDA_PRODUCCION','CONSUMO_VENTA_RECETA','MERMA','AJUSTE_POSITIVO','AJUSTE_NEGATIVO')),
 cantidad numeric(16,6) NOT NULL CHECK(cantidad>0),
 costo_unitario_aplicado numeric(16,6) NOT NULL CHECK(costo_unitario_aplicado>=0),
 stock_anterior numeric(16,6) NOT NULL DEFAULT 0, stock_posterior numeric(16,6) NOT NULL DEFAULT 0,
 compra_detalle_id bigint UNIQUE, tanda_consumo_id bigint UNIQUE, tanda_salida_id bigint UNIQUE,
 orden_consumo_id bigint UNIQUE, merma_id bigint UNIQUE,
 motivo text NOT NULL, clave_idempotencia uuid NOT NULL UNIQUE,
 created_at timestamptz NOT NULL DEFAULT now(),
 FOREIGN KEY(sucursal_id,insumo_id) REFERENCES inventario_sucursal ON DELETE RESTRICT,
 FOREIGN KEY(usuario_id,sucursal_id) REFERENCES usuario_sucursales ON DELETE RESTRICT,
 FOREIGN KEY(compra_detalle_id,sucursal_id,insumo_id) REFERENCES compra_detalles(id,sucursal_id,insumo_id) ON DELETE RESTRICT,
 FOREIGN KEY(tanda_consumo_id,sucursal_id,insumo_id) REFERENCES tanda_consumos(id,sucursal_id,insumo_id) ON DELETE RESTRICT,
 FOREIGN KEY(tanda_salida_id,sucursal_id,insumo_id) REFERENCES tandas_spiedo(id,sucursal_id,insumo_pollo_cocido_id) ON DELETE RESTRICT,
 FOREIGN KEY(orden_consumo_id,sucursal_id,insumo_id) REFERENCES orden_consumos(id,sucursal_id,insumo_id) ON DELETE RESTRICT,
 FOREIGN KEY(merma_id,sucursal_id,insumo_id) REFERENCES registro_mermas(id,sucursal_id,insumo_id) ON DELETE RESTRICT,
 CHECK(num_nonnulls(compra_detalle_id,tanda_consumo_id,tanda_salida_id,orden_consumo_id,merma_id)=
 CASE WHEN tipo_movimiento IN ('APERTURA','AJUSTE_POSITIVO','AJUSTE_NEGATIVO') THEN 0 ELSE 1 END),
 CHECK((tipo_movimiento='COMPRA_PROVEEDOR')=(compra_detalle_id IS NOT NULL)),
 CHECK((tipo_movimiento='CONSUMO_PRODUCCION')=(tanda_consumo_id IS NOT NULL)),
 CHECK((tipo_movimiento='SALIDA_PRODUCCION')=(tanda_salida_id IS NOT NULL)),
 CHECK((tipo_movimiento='CONSUMO_VENTA_RECETA')=(orden_consumo_id IS NOT NULL)),
 CHECK((tipo_movimiento='MERMA')=(merma_id IS NOT NULL)),
 CHECK(stock_anterior>=0 AND stock_posterior>=0)
);
CREATE INDEX idx_kardex_sucursal_insumo_fecha ON movimientos_inventario(sucursal_id,insumo_id,created_at,id);
CREATE UNIQUE INDEX uq_apertura_stock ON movimientos_inventario(sucursal_id,insumo_id) WHERE tipo_movimiento='APERTURA';

-- 7. DELIVERY: datos historicos del envio, catalogo externo y liquidaciones.
CREATE TABLE integraciones_delivery (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 sucursal_id bigint NOT NULL REFERENCES sucursales ON DELETE RESTRICT,
 codigo varchar(40) NOT NULL, nombre varchar(100) NOT NULL, activa boolean NOT NULL DEFAULT true,
 UNIQUE(sucursal_id,codigo), UNIQUE(id,sucursal_id)
);
CREATE TABLE delivery_producto_mapeos (
 integracion_id bigint NOT NULL, sucursal_id bigint NOT NULL, codigo_producto_externo varchar(120) NOT NULL,
 producto_id bigint NOT NULL, PRIMARY KEY(integracion_id,codigo_producto_externo),
 FOREIGN KEY(integracion_id,sucursal_id) REFERENCES integraciones_delivery(id,sucursal_id) ON DELETE RESTRICT,
 FOREIGN KEY(sucursal_id,producto_id) REFERENCES productos_sucursal ON DELETE RESTRICT
);
CREATE TABLE repartidores (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 sucursal_id bigint NOT NULL REFERENCES sucursales ON DELETE RESTRICT,
 nombre varchar(150) NOT NULL, telefono varchar(30), activo boolean NOT NULL DEFAULT true,
 UNIQUE(id,sucursal_id)
);
CREATE TABLE orden_entregas (
 orden_id bigint PRIMARY KEY, sucursal_id bigint NOT NULL,
 integracion_id bigint, codigo_pedido_externo varchar(120), repartidor_id bigint,
 destinatario_nombre varchar(150) NOT NULL, telefono_contacto varchar(30) NOT NULL,
 direccion_entrega text NOT NULL, referencias_direccion text,
 estado varchar(20) NOT NULL DEFAULT 'PENDIENTE' CHECK(estado IN ('PENDIENTE','ASIGNADO','EN_CAMINO','ENTREGADO','CANCELADO')),
 fecha_salida timestamptz, fecha_entrega timestamptz,
 costo_envio_cobrado numeric(12,2) NOT NULL DEFAULT 0 CHECK(costo_envio_cobrado>=0),
 FOREIGN KEY(orden_id,sucursal_id) REFERENCES ordenes(id,sucursal_id) ON DELETE RESTRICT,
 FOREIGN KEY(integracion_id,sucursal_id) REFERENCES integraciones_delivery(id,sucursal_id) ON DELETE RESTRICT,
 FOREIGN KEY(repartidor_id,sucursal_id) REFERENCES repartidores(id,sucursal_id) ON DELETE RESTRICT,
 CHECK((integracion_id IS NULL)=(codigo_pedido_externo IS NULL)),
 CHECK(fecha_entrega IS NULL OR (fecha_salida IS NOT NULL AND fecha_entrega>=fecha_salida))
);
CREATE UNIQUE INDEX uq_pedido_externo ON orden_entregas(integracion_id,codigo_pedido_externo) WHERE integracion_id IS NOT NULL;
CREATE TABLE delivery_webhook_eventos (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 integracion_id bigint NOT NULL REFERENCES integraciones_delivery ON DELETE RESTRICT,
 evento_externo_id varchar(150) NOT NULL, payload jsonb NOT NULL,
 estado varchar(15) NOT NULL DEFAULT 'PENDIENTE' CHECK(estado IN ('PENDIENTE','PROCESADO','ERROR')),
 recibido_at timestamptz NOT NULL DEFAULT now(), procesado_at timestamptz, error_detalle text,
 UNIQUE(integracion_id,evento_externo_id)
);
CREATE TABLE delivery_liquidaciones (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, integracion_id bigint NOT NULL, sucursal_id bigint NOT NULL,
 referencia varchar(120) NOT NULL, fecha_liquidacion date NOT NULL,
 importe_recibido numeric(12,2) NOT NULL CHECK(importe_recibido>=0),
 UNIQUE(integracion_id,referencia), UNIQUE(id,integracion_id,sucursal_id),
 FOREIGN KEY(integracion_id,sucursal_id) REFERENCES integraciones_delivery(id,sucursal_id) ON DELETE RESTRICT
);
CREATE TABLE delivery_liquidacion_detalles (
 liquidacion_id bigint NOT NULL, integracion_id bigint NOT NULL, sucursal_id bigint NOT NULL,
 orden_id bigint NOT NULL UNIQUE REFERENCES orden_entregas(orden_id) ON DELETE RESTRICT,
 importe_bruto numeric(12,2) NOT NULL CHECK(importe_bruto>=0),
 comision numeric(12,2) NOT NULL CHECK(comision>=0), ajustes numeric(12,2) NOT NULL DEFAULT 0,
 importe_neto numeric(12,2) GENERATED ALWAYS AS (importe_bruto-comision+ajustes) STORED,
 PRIMARY KEY(liquidacion_id,orden_id),
 FOREIGN KEY(liquidacion_id,integracion_id,sucursal_id) REFERENCES delivery_liquidaciones(id,integracion_id,sucursal_id) ON DELETE RESTRICT,
 FOREIGN KEY(orden_id,sucursal_id) REFERENCES ordenes(id,sucursal_id) ON DELETE RESTRICT
);

-- 8. IMPRESION, AUDITORIA Y DATOS PARA ANALITICA.
CREATE TABLE impresoras_termicas (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 sucursal_id bigint NOT NULL REFERENCES sucursales ON DELETE RESTRICT,
 codigo varchar(30) NOT NULL, nombre varchar(100) NOT NULL, direccion_ip inet NOT NULL,
 puerto_tcp int NOT NULL DEFAULT 9100 CHECK(puerto_tcp BETWEEN 1 AND 65535),
 tipo_impresora varchar(25) NOT NULL CHECK(tipo_impresora IN ('RECIBO_CAJA','COMANDA_COCINA','DESPACHO_DELIVERY')),
 ancho_papel_mm int NOT NULL DEFAULT 80 CHECK(ancho_papel_mm IN (58,80)),
 caracteres_por_linea int NOT NULL DEFAULT 48 CHECK(caracteres_por_linea IN (32,42,48)),
 abre_cajon_dinero boolean NOT NULL DEFAULT false, corta_papel_automatico boolean NOT NULL DEFAULT true,
 activa boolean NOT NULL DEFAULT true, UNIQUE(sucursal_id,codigo), UNIQUE(id,sucursal_id)
);
CREATE TABLE trabajos_impresion (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, sucursal_id bigint NOT NULL,
 orden_id bigint NOT NULL, impresora_id bigint NOT NULL,
 clave_idempotencia uuid NOT NULL UNIQUE, contenido jsonb NOT NULL,
 estado varchar(15) NOT NULL DEFAULT 'PENDIENTE' CHECK(estado IN ('PENDIENTE','PROCESANDO','ENVIADO','ERROR')),
 intentos int NOT NULL DEFAULT 0 CHECK(intentos>=0), ultimo_error text,
 es_reimpresion boolean NOT NULL DEFAULT false, usuario_solicito_id bigint NOT NULL,
 created_at timestamptz NOT NULL DEFAULT now(), enviado_at timestamptz,
 FOREIGN KEY(orden_id,sucursal_id) REFERENCES ordenes(id,sucursal_id) ON DELETE RESTRICT,
 FOREIGN KEY(impresora_id,sucursal_id) REFERENCES impresoras_termicas(id,sucursal_id) ON DELETE RESTRICT,
 FOREIGN KEY(usuario_solicito_id,sucursal_id) REFERENCES usuario_sucursales ON DELETE RESTRICT
);
CREATE INDEX idx_trabajos_pendientes ON trabajos_impresion(estado,created_at) WHERE estado<>'ENVIADO';
CREATE TABLE registro_eventos_auditoria (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY, sucursal_id bigint REFERENCES sucursales ON DELETE RESTRICT,
 usuario_id bigint REFERENCES usuarios ON DELETE RESTRICT,
 tabla_afectada text NOT NULL, registro_id text, accion varchar(10) NOT NULL CHECK(accion IN ('INSERT','UPDATE','DELETE')),
 datos_anteriores jsonb, datos_nuevos jsonb, usuario_postgres text NOT NULL DEFAULT session_user,
 created_at timestamptz NOT NULL DEFAULT now()
);
CREATE INDEX idx_auditoria_tabla_fecha ON registro_eventos_auditoria(tabla_afectada,created_at);
CREATE TABLE dataset_demanda_horaria (
 id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
 sucursal_id bigint NOT NULL REFERENCES sucursales ON DELETE RESTRICT,
 canal_venta_id bigint NOT NULL REFERENCES canales_venta ON DELETE RESTRICT,
 fecha date NOT NULL, hora int NOT NULL CHECK(hora BETWEEN 0 AND 23),
 anio int GENERATED ALWAYS AS (extract(year FROM fecha)::int) STORED,
 mes int GENERATED ALWAYS AS (extract(month FROM fecha)::int) STORED,
 dia int GENERATED ALWAYS AS (extract(day FROM fecha)::int) STORED,
 dia_semana int GENERATED ALWAYS AS (extract(isodow FROM fecha)::int) STORED,
 cantidad_pollos_enteros_equivalente numeric(16,6) NOT NULL CHECK(cantidad_pollos_enteros_equivalente>=0),
 total_ordenes_atendidas int NOT NULL CHECK(total_ordenes_atendidas>=0),
 total_ingresos_brutos numeric(12,2) NOT NULL CHECK(total_ingresos_brutos>=0),
 es_feriado boolean NOT NULL DEFAULT false, es_quincena_fin_mes boolean NOT NULL DEFAULT false,
 temperatura_promedio_celsius numeric(5,2), precipitacion_mm numeric(8,2) CHECK(precipitacion_mm>=0),
 minutos_sin_stock int NOT NULL DEFAULT 0 CHECK(minutos_sin_stock BETWEEN 0 AND 60),
 actualizado_at timestamptz NOT NULL DEFAULT now(), UNIQUE(sucursal_id,fecha,hora,canal_venta_id)
);
CREATE TABLE correlativos_comanda (
 sucursal_id bigint NOT NULL REFERENCES sucursales ON DELETE RESTRICT, fecha date NOT NULL,
 ultimo_numero bigint NOT NULL CHECK(ultimo_numero>0), PRIMARY KEY(sucursal_id,fecha)
);

-- Copia de los cambios reales elegidos: editar el modificador del catalogo no
-- modifica una venta anterior. Los consumos finales tambien quedan congelados.
CREATE TABLE orden_modificador_insumos (
 seleccion_id bigint NOT NULL REFERENCES orden_detalle_modificadores ON DELETE RESTRICT,
 insumo_id bigint NOT NULL REFERENCES insumos ON DELETE RESTRICT,
 cantidad_delta_aplicada numeric(16,6) NOT NULL CHECK(cantidad_delta_aplicada<>0),
 PRIMARY KEY(seleccion_id,insumo_id)
);
ALTER TABLE turnos_caja ADD COLUMN version_bloqueo bigint NOT NULL DEFAULT 0;
ALTER TABLE turnos_caja ADD CONSTRAINT ck_auditoria_completa CHECK(
 (estado='AUDITADO' AND usuario_audito_id IS NOT NULL AND fecha_auditoria IS NOT NULL)
 OR (estado<>'AUDITADO' AND usuario_audito_id IS NULL AND fecha_auditoria IS NULL));
ALTER TABLE orden_consumos ADD CONSTRAINT uq_consumo_detalle_insumo UNIQUE(orden_detalle_id,insumo_id);
ALTER TABLE registro_mermas ADD COLUMN consumo_venta_id bigint;
ALTER TABLE registro_mermas ADD CONSTRAINT fk_merma_consumo
 FOREIGN KEY(consumo_venta_id,sucursal_id,insumo_id) REFERENCES orden_consumos(id,sucursal_id,insumo_id) ON DELETE RESTRICT;
ALTER TABLE registro_mermas ADD CONSTRAINT ck_merma_consumida
 CHECK((tratamiento_stock='YA_CONSUMIDO')=(consumo_venta_id IS NOT NULL));
ALTER TABLE orden_entregas ADD CONSTRAINT uq_entrega_integracion UNIQUE(orden_id,integracion_id,sucursal_id);
ALTER TABLE delivery_liquidacion_detalles ADD CONSTRAINT fk_liquidacion_entrega_integracion
 FOREIGN KEY(orden_id,integracion_id,sucursal_id) REFERENCES orden_entregas(orden_id,integracion_id,sucursal_id) ON DELETE RESTRICT;
ALTER TABLE arqueos_medios_pago DROP CONSTRAINT arqueos_medios_pago_monto_declarado_check;
ALTER TABLE arqueos_medios_pago ADD CONSTRAINT ck_declarado_efectivo
 CHECK(tipo_agrupacion<>'EFECTIVO' OR monto_declarado>=0);

-- 9. VISTAS: importes derivados, sin acumulados editables que puedan desfasarse.
CREATE VIEW v_totales_orden AS
 SELECT o.id AS orden_id,o.sucursal_id,
 coalesce(d.subtotal,0)::numeric(12,2) AS subtotal,
 coalesce(d.descuentos,0)::numeric(12,2) AS descuentos_lineas,
 o.descuento AS descuento_orden,
 (coalesce(d.neto,0)-o.descuento)::numeric(12,2) AS venta_productos,
 coalesce(e.costo_envio_cobrado,0)::numeric(12,2) AS envio,
 (coalesce(d.neto,0)-o.descuento+coalesce(e.costo_envio_cobrado,0))::numeric(12,2) AS total_cliente,
 round((coalesce(d.neto,0)-o.descuento)*o.porcentaje_comision_aplicado/100,2) AS comision_canal,
 coalesce(p.importe,0)::numeric(12,2) AS total_cobrado,
 coalesce(r.importe,0)::numeric(12,2) AS total_devuelto,
 (coalesce(p.importe,0)-coalesce(r.importe,0))::numeric(12,2) AS cobro_retenido,
 CASE WHEN coalesce(r.importe,0)>0 AND coalesce(r.importe,0)=coalesce(p.importe,0) THEN 'DEVUELTO_TOTAL'
 WHEN coalesce(r.importe,0)>0 THEN 'DEVUELTO_PARCIAL'
 WHEN coalesce(p.importe,0)>0 AND coalesce(p.importe,0)=coalesce(d.neto,0)-o.descuento+coalesce(e.costo_envio_cobrado,0) THEN 'PAGADO'
 WHEN coalesce(p.importe,0)>0 THEN 'PARCIAL' ELSE 'PENDIENTE' END AS estado_pago
 FROM ordenes o
 LEFT JOIN LATERAL (SELECT sum(subtotal) subtotal,sum(descuento) descuentos,sum(total_linea) neto
   FROM orden_detalles WHERE orden_id=o.id) d ON true
 LEFT JOIN orden_entregas e ON e.orden_id=o.id
 LEFT JOIN LATERAL (SELECT sum(monto_pagado) importe FROM orden_pagos WHERE orden_id=o.id) p ON true
 LEFT JOIN LATERAL (SELECT sum(r.monto) importe FROM devoluciones_pago r JOIN orden_pagos p ON p.id=r.pago_id WHERE p.orden_id=o.id) r ON true;

CREATE VIEW v_saldos_turno_medios AS
 SELECT t.id turno_caja_id,t.sucursal_id,g.tipo_agrupacion,
 (CASE WHEN g.tipo_agrupacion='EFECTIVO' THEN t.monto_apertura ELSE 0 END
 +coalesce(p.importe,0)-coalesce(r.importe,0)
 +CASE WHEN g.tipo_agrupacion='EFECTIVO' THEN coalesce(m.importe,0) ELSE 0 END)::numeric(12,2) monto_esperado
 FROM turnos_caja t CROSS JOIN (VALUES ('EFECTIVO'),('QR'),('TARJETA'),('OTRO')) g(tipo_agrupacion)
 LEFT JOIN LATERAL (SELECT sum(monto_pagado) importe FROM orden_pagos
   WHERE turno_caja_id=t.id AND tipo_agrupacion=g.tipo_agrupacion) p ON true
 LEFT JOIN LATERAL (SELECT sum(monto) importe FROM devoluciones_pago
   WHERE turno_caja_id=t.id AND tipo_agrupacion=g.tipo_agrupacion) r ON true
 LEFT JOIN LATERAL (SELECT sum(CASE WHEN tipo='INGRESO_EXTRA' THEN monto ELSE -monto END) importe
   FROM movimientos_caja WHERE turno_caja_id=t.id) m ON true;
CREATE VIEW v_auditoria_arqueos_ciegos AS
 SELECT t.id turno_id,t.sucursal_id,t.usuario_id,t.estado,t.fecha_apertura,t.fecha_cierre,
 CASE WHEN t.estado='ABIERTO' THEN 'SIN_CERRAR'
 WHEN EXISTS(SELECT 1 FROM arqueos_medios_pago a WHERE a.turno_caja_id=t.id AND (a.diferencia<>0 OR a.diferencia IS NULL))
 THEN 'CON_DIFERENCIAS' ELSE 'CUADRE_PERFECTO' END diagnostico_global
 FROM turnos_caja t;
CREATE VIEW v_control_tandas_spiedo AS
 SELECT t.*,t.pollos_listos_para_venta-t.pollos_vendidos-t.pollos_mermados AS pollos_disponibles_actuales
 FROM tandas_spiedo t;
CREATE VIEW v_historial_costos_proveedor AS
 SELECT c.proveedor_id,c.sucursal_id,c.fecha_recepcion,c.documento_proveedor,d.insumo_id,
 d.cantidad_compra,d.presentacion_nombre,d.factor_a_unidad_base,d.cantidad_base,d.total_linea,
 round(d.total_linea/d.cantidad_base,6) costo_por_unidad_base
 FROM compras c JOIN compra_detalles d ON d.compra_id=c.id WHERE c.estado='RECIBIDA';
CREATE VIEW v_comandas_cocina_operativa AS
 SELECT o.id orden_id,o.sucursal_id,o.numero_comanda,o.mesa_id,o.estado_comanda,
 o.notas_cliente_comanda,o.created_at,od.id detalle_id,od.producto_nombre_aplicado,
 od.cantidad,od.notas_especiales
 FROM ordenes o JOIN orden_detalles od ON od.orden_id=o.id
 WHERE o.estado_comanda IN ('PENDIENTE','EN_PREPARACION','LISTO_PARA_ENTREGA');
CREATE VIEW v_rentabilidad_orden_admin AS
 SELECT v.*,o.estado_cuenta,o.estado_comanda,
 coalesce(l.comision,v.comision_canal) AS comision_para_margen,
 (l.orden_id IS NULL) AS comision_estimada,
 coalesce(c.costo,0) costo_insumos_historico,
 EXISTS(SELECT 1 FROM orden_detalles d WHERE d.orden_id=o.id
   AND NOT EXISTS(SELECT 1 FROM orden_consumos c WHERE c.orden_detalle_id=d.id)) AS costo_pendiente,
 CASE WHEN NOT EXISTS(SELECT 1 FROM orden_detalles d WHERE d.orden_id=o.id
   AND NOT EXISTS(SELECT 1 FROM orden_consumos c WHERE c.orden_detalle_id=d.id))
 THEN v.cobro_retenido-coalesce(l.comision,v.comision_canal)-coalesce(c.costo,0) ELSE NULL END AS margen_tras_comision_y_consumo
 FROM v_totales_orden v JOIN ordenes o ON o.id=v.orden_id
 LEFT JOIN delivery_liquidacion_detalles l ON l.orden_id=o.id
 LEFT JOIN LATERAL (SELECT sum(c.costo_total) costo FROM orden_consumos c
   JOIN orden_detalles d ON d.id=c.orden_detalle_id WHERE d.orden_id=o.id) c ON true;
-- El margen de orden no es ganancia neta: restar gastos operativos y perdidas
-- NO incluidas en consumos. Compras de stock y retiros de la duena no son gastos
-- de operacion. Una merma YA_CONSUMIDO informa perdida, no duplica su costo.

-- 10. FUNCIONES COMUNES Y TRAZABILIDAD.
CREATE FUNCTION fn_inmutable() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 RAISE EXCEPTION '% es un registro historico: no admite %; registre una operacion compensatoria',TG_TABLE_NAME,TG_OP;
END $$;
CREATE FUNCTION fn_exigir_permiso(p_usuario bigint,p_sucursal bigint,p_permiso text)
 RETURNS void LANGUAGE plpgsql AS $$ BEGIN
 IF NOT EXISTS(SELECT 1 FROM usuario_sucursales us JOIN usuarios u ON u.id=us.usuario_id
 JOIN rol_permisos rp ON rp.rol_id=us.rol_id JOIN permisos p ON p.id=rp.permiso_id
 WHERE us.usuario_id=p_usuario AND us.sucursal_id=p_sucursal AND us.activo AND u.activo AND p.codigo=p_permiso) THEN
 RAISE EXCEPTION 'Usuario % sin permiso % en sucursal %',p_usuario,p_permiso,p_sucursal;
 END IF;
END $$;
CREATE FUNCTION fn_turno_abierto(p_turno bigint,p_sucursal bigint) RETURNS void LANGUAGE plpgsql AS $$
DECLARE v_estado text; BEGIN
 UPDATE turnos_caja SET version_bloqueo=version_bloqueo+1
 WHERE id=p_turno AND sucursal_id=p_sucursal RETURNING estado INTO v_estado;
 IF v_estado IS DISTINCT FROM 'ABIERTO' THEN RAISE EXCEPTION 'El turno no existe, no pertenece a la sucursal o esta cerrado'; END IF;
END $$;
CREATE FUNCTION fn_auditar() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_new jsonb;v_old jsonb;v_actor bigint;v_sucursal bigint; BEGIN
 IF TG_OP<>'DELETE' THEN v_new=to_jsonb(NEW); END IF;
 IF TG_OP<>'INSERT' THEN v_old=to_jsonb(OLD); END IF;
 v_actor=nullif(current_setting('spiedo.usuario_id',true),'')::bigint;
 v_sucursal=(coalesce(v_new,v_old)->>'sucursal_id')::bigint;
 INSERT INTO registro_eventos_auditoria(sucursal_id,usuario_id,tabla_afectada,registro_id,accion,datos_anteriores,datos_nuevos)
 VALUES(v_sucursal,v_actor,TG_TABLE_NAME,coalesce(v_new,v_old)->>'id',TG_OP,v_old,v_new);
 RETURN NULL;
END $$;
CREATE FUNCTION fn_actualizar_fecha() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 NEW.updated_at=clock_timestamp(); RETURN NEW;
END $$;
CREATE FUNCTION fn_siguiente_comanda(p_sucursal bigint) RETURNS text LANGUAGE plpgsql AS $$
DECLARE v_fecha date;v_num bigint; BEGIN
 SELECT (clock_timestamp() AT TIME ZONE zona_horaria)::date INTO STRICT v_fecha FROM sucursales WHERE id=p_sucursal;
 INSERT INTO correlativos_comanda(sucursal_id,fecha,ultimo_numero) VALUES(p_sucursal,v_fecha,1)
 ON CONFLICT(sucursal_id,fecha) DO UPDATE SET ultimo_numero=correlativos_comanda.ultimo_numero+1 RETURNING ultimo_numero INTO v_num;
 RETURN 'SP-'||to_char(v_fecha,'YYMMDD')||'-'||v_num::text;
END $$;

-- El estado del saldo se modifica SOLO al insertar en el kardex.
CREATE FUNCTION fn_proteger_saldo() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF TG_OP='INSERT' AND (NEW.stock_actual<>0 OR NEW.costo_unitario_promedio<>0) THEN
 RAISE EXCEPTION 'Crear existencias en cero y registrar APERTURA en movimientos_inventario'; END IF;
 IF TG_OP='UPDATE' AND pg_trigger_depth()<2 AND
 (NEW.stock_actual<>OLD.stock_actual OR NEW.costo_unitario_promedio<>OLD.costo_unitario_promedio) THEN
 RAISE EXCEPTION 'No editar saldos: insertar un movimiento de inventario'; END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_proteger_saldo BEFORE INSERT OR UPDATE ON inventario_sucursal FOR EACH ROW EXECUTE FUNCTION fn_proteger_saldo();
CREATE FUNCTION fn_kardex() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_inv inventario_sucursal%ROWTYPE;v_signo int;v_control boolean; BEGIN
 PERFORM fn_exigir_permiso(NEW.usuario_id,NEW.sucursal_id,
 CASE WHEN NEW.tipo_movimiento IN ('APERTURA','AJUSTE_POSITIVO','AJUSTE_NEGATIVO') THEN 'AJUSTAR_INVENTARIO' ELSE 'OPERAR_INVENTARIO' END);
 IF NEW.tipo_movimiento NOT IN ('APERTURA','AJUSTE_POSITIVO','AJUSTE_NEGATIVO') AND pg_trigger_depth()<2 THEN
 RAISE EXCEPTION 'El movimiento se genera desde su documento de origen, no manualmente'; END IF;
 SELECT controla_tandas INTO v_control FROM insumos WHERE id=NEW.insumo_id;
 IF v_control AND NEW.tipo_movimiento IN ('APERTURA','AJUSTE_POSITIVO','AJUSTE_NEGATIVO','COMPRA_PROVEEDOR') THEN
 RAISE EXCEPTION 'El insumo controlado por tandas entra por produccion y sale por consumo o merma'; END IF;
 INSERT INTO inventario_sucursal(sucursal_id,insumo_id) VALUES(NEW.sucursal_id,NEW.insumo_id) ON CONFLICT DO NOTHING;
 SELECT * INTO STRICT v_inv FROM inventario_sucursal WHERE sucursal_id=NEW.sucursal_id AND insumo_id=NEW.insumo_id FOR UPDATE;
 v_signo=CASE WHEN NEW.tipo_movimiento IN ('APERTURA','COMPRA_PROVEEDOR','SALIDA_PRODUCCION','AJUSTE_POSITIVO') THEN 1 ELSE -1 END;
 NEW.stock_anterior=v_inv.stock_actual;
 NEW.stock_posterior=v_inv.stock_actual+v_signo*NEW.cantidad;
 IF NEW.stock_posterior<0 THEN RAISE EXCEPTION 'Stock insuficiente de insumo % en sucursal %',NEW.insumo_id,NEW.sucursal_id; END IF;
 IF v_signo=-1 THEN NEW.costo_unitario_aplicado=v_inv.costo_unitario_promedio; END IF;
 UPDATE inventario_sucursal SET stock_actual=NEW.stock_posterior,
 costo_unitario_promedio=CASE WHEN v_signo=1 THEN
 round((v_inv.stock_actual*v_inv.costo_unitario_promedio+NEW.cantidad*NEW.costo_unitario_aplicado)/NEW.stock_posterior,6)
 ELSE v_inv.costo_unitario_promedio END,updated_at=clock_timestamp()
 WHERE sucursal_id=NEW.sucursal_id AND insumo_id=NEW.insumo_id;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_kardex BEFORE INSERT ON movimientos_inventario FOR EACH ROW EXECUTE FUNCTION fn_kardex();

-- Compras confirmadas: reciben stock una sola vez y congelan el documento.
CREATE FUNCTION fn_guardar_compra_detalle() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_compra bigint;v_estado text; BEGIN
 v_compra=CASE WHEN TG_OP='DELETE' THEN OLD.compra_id ELSE NEW.compra_id END;
 IF TG_OP='UPDATE' AND (NEW.compra_id,NEW.sucursal_id) IS DISTINCT FROM (OLD.compra_id,OLD.sucursal_id) THEN
 RAISE EXCEPTION 'No se puede mover el detalle a otra compra'; END IF;
 SELECT estado INTO STRICT v_estado FROM compras WHERE id=v_compra FOR UPDATE;
 IF v_estado<>'BORRADOR' THEN RAISE EXCEPTION 'Compra recibida: detalle inmutable'; END IF;
 IF TG_OP='DELETE' THEN RETURN OLD; END IF; RETURN NEW;
END $$;
CREATE TRIGGER trg_compra_detalle BEFORE INSERT OR UPDATE OR DELETE ON compra_detalles FOR EACH ROW EXECUTE FUNCTION fn_guardar_compra_detalle();
CREATE FUNCTION fn_compra_estado() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE d compra_detalles%ROWTYPE; BEGIN
 IF TG_OP='INSERT' THEN
 IF NEW.estado<>'BORRADOR' THEN RAISE EXCEPTION 'Crear la compra como BORRADOR'; END IF; RETURN NEW; END IF;
 IF OLD.estado='RECIBIDA' THEN RAISE EXCEPTION 'Compra recibida inmutable; una devolucion de proveedor requiere documento compensatorio'; END IF;
 IF NEW.estado='RECIBIDA' THEN
 PERFORM fn_exigir_permiso(NEW.usuario_id,NEW.sucursal_id,'RECIBIR_COMPRA');
 IF NOT EXISTS(SELECT 1 FROM compra_detalles WHERE compra_id=NEW.id) THEN RAISE EXCEPTION 'Compra sin detalles'; END IF;
 NEW.fecha_recepcion=coalesce(NEW.fecha_recepcion,clock_timestamp());
 END IF; RETURN NEW;
END $$;
CREATE TRIGGER trg_compra_estado BEFORE INSERT OR UPDATE ON compras FOR EACH ROW EXECUTE FUNCTION fn_compra_estado();
CREATE FUNCTION fn_compra_recibir() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE d compra_detalles%ROWTYPE; BEGIN
 IF NEW.estado='RECIBIDA' AND OLD.estado='BORRADOR' THEN
 FOR d IN SELECT * FROM compra_detalles WHERE compra_id=NEW.id ORDER BY insumo_id LOOP
 INSERT INTO movimientos_inventario(sucursal_id,insumo_id,usuario_id,tipo_movimiento,cantidad,costo_unitario_aplicado,compra_detalle_id,motivo,clave_idempotencia)
 VALUES(NEW.sucursal_id,d.insumo_id,NEW.usuario_id,'COMPRA_PROVEEDOR',d.cantidad_base,round(d.total_linea/d.cantidad_base,6),d.id,'Recepcion compra '||NEW.id,gen_random_uuid());
 END LOOP; END IF; RETURN NULL;
END $$;
CREATE TRIGGER trg_compra_recibir AFTER UPDATE ON compras FOR EACH ROW EXECUTE FUNCTION fn_compra_recibir();

-- Las recetas publicadas y sus ingredientes conservan el historial.
CREATE FUNCTION fn_proteger_receta() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_id bigint;v_estado text; BEGIN
 v_id=CASE WHEN TG_OP='DELETE' THEN OLD.receta_id ELSE NEW.receta_id END;
 IF TG_OP='UPDATE' AND NEW.receta_id<>OLD.receta_id THEN RAISE EXCEPTION 'No mover ingredientes entre versiones'; END IF;
 SELECT estado INTO STRICT v_estado FROM recetas WHERE id=v_id FOR UPDATE;
 IF v_estado<>'BORRADOR' THEN RAISE EXCEPTION 'Crear otra version para modificar una receta publicada'; END IF;
 IF TG_OP='DELETE' THEN RETURN OLD; END IF; RETURN NEW;
END $$;
CREATE TRIGGER trg_receta_ingredientes BEFORE INSERT OR UPDATE OR DELETE ON recetas_escandallo FOR EACH ROW EXECUTE FUNCTION fn_proteger_receta();
CREATE FUNCTION fn_receta_estado() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF TG_OP='INSERT' THEN
 IF NEW.estado<>'BORRADOR' THEN RAISE EXCEPTION 'Crear receta en BORRADOR'; END IF; RETURN NEW; END IF;
 IF OLD.estado<>'BORRADOR' AND NOT (OLD.estado='PUBLICADA' AND NEW.estado='RETIRADA'
 AND (to_jsonb(NEW)-'estado')=(to_jsonb(OLD)-'estado')) THEN RAISE EXCEPTION 'Receta publicada inmutable'; END IF;
 IF NEW.estado='PUBLICADA' AND NOT EXISTS(SELECT 1 FROM recetas_escandallo WHERE receta_id=NEW.id) THEN RAISE EXCEPTION 'No publicar una receta vacia'; END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_receta_estado BEFORE INSERT OR UPDATE ON recetas FOR EACH ROW EXECUTE FUNCTION fn_receta_estado();

-- 11. REGLAS DE VENTA, PAGO, DEVOLUCION Y CIERRE.
CREATE FUNCTION fn_orden_estado() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v v_totales_orden%ROWTYPE; BEGIN
 IF TG_OP='INSERT' THEN
 IF NEW.estado_cuenta<>'ABIERTA' OR NEW.estado_comanda<>'PENDIENTE' THEN RAISE EXCEPTION 'Crear orden abierta y pendiente'; END IF;
 PERFORM fn_exigir_permiso(NEW.usuario_cajero_id,NEW.sucursal_id,'CREAR_ORDEN');
 IF NEW.descuento>0 THEN PERFORM fn_exigir_permiso(NEW.usuario_autorizo_descuento_id,NEW.sucursal_id,'AUTORIZAR_DESCUENTO'); END IF;
 IF NEW.numero_comanda IS NULL OR btrim(NEW.numero_comanda)='' THEN NEW.numero_comanda=fn_siguiente_comanda(NEW.sucursal_id); END IF;
 RETURN NEW; END IF;
 SELECT * INTO STRICT v FROM v_totales_orden WHERE orden_id=OLD.id;
 IF NEW.descuento>0 AND (NEW.descuento,NEW.usuario_autorizo_descuento_id) IS DISTINCT FROM
 (OLD.descuento,OLD.usuario_autorizo_descuento_id) THEN
 PERFORM fn_exigir_permiso(NEW.usuario_autorizo_descuento_id,NEW.sucursal_id,'AUTORIZAR_DESCUENTO'); END IF;
 IF (OLD.estado_cuenta<>'ABIERTA' OR v.total_cobrado>0) AND
 (to_jsonb(NEW)-ARRAY['estado_cuenta','estado_comanda','fecha_cancelacion','usuario_cancelo_id','motivo_cancelacion','fecha_despachado','notas_cliente_comanda','version','updated_at'])
 IS DISTINCT FROM
 (to_jsonb(OLD)-ARRAY['estado_cuenta','estado_comanda','fecha_cancelacion','usuario_cancelo_id','motivo_cancelacion','fecha_despachado','notas_cliente_comanda','version','updated_at']) THEN
 RAISE EXCEPTION 'Datos financieros congelados desde el primer pago o cierre'; END IF;
 IF OLD.estado_cuenta='CANCELADA' THEN RAISE EXCEPTION 'Orden cancelada inmutable'; END IF;
 IF NEW.estado_cuenta<>OLD.estado_cuenta THEN
 IF NEW.estado_cuenta='CERRADA' THEN
 IF OLD.estado_cuenta<>'ABIERTA' OR NOT EXISTS(SELECT 1 FROM orden_detalles WHERE orden_id=OLD.id)
 OR v.total_cobrado<>v.total_cliente OR v.total_devuelto<>0 THEN RAISE EXCEPTION 'Para cerrar se requieren detalles y cobro completo sin devolucion'; END IF;
 ELSIF NEW.estado_cuenta='CANCELADA' THEN
 PERFORM fn_exigir_permiso(NEW.usuario_cancelo_id,NEW.sucursal_id,'CANCELAR_ORDEN');
 IF v.cobro_retenido<>0 THEN RAISE EXCEPTION 'Devolver los pagos antes de cancelar'; END IF;
 ELSE RAISE EXCEPTION 'No reabrir una cuenta cerrada'; END IF;
 END IF;
 IF NEW.estado_comanda<>OLD.estado_comanda AND NOT (
 (OLD.estado_comanda='PENDIENTE' AND NEW.estado_comanda IN ('EN_PREPARACION','CANCELADO')) OR
 (OLD.estado_comanda='EN_PREPARACION' AND NEW.estado_comanda IN ('LISTO_PARA_ENTREGA','CANCELADO')) OR
 (OLD.estado_comanda='LISTO_PARA_ENTREGA' AND NEW.estado_comanda IN ('ENTREGADO','CANCELADO')) OR
 (OLD.estado_comanda='ENTREGADO' AND NEW.estado_comanda='CANCELADO')) THEN RAISE EXCEPTION 'Transicion de preparacion invalida'; END IF;
 IF NEW.estado_comanda='ENTREGADO' AND OLD.estado_comanda<>'ENTREGADO' THEN
 IF EXISTS(SELECT 1 FROM orden_detalles d WHERE d.orden_id=NEW.id AND NOT EXISTS
 (SELECT 1 FROM orden_consumos c WHERE c.orden_detalle_id=d.id)) THEN RAISE EXCEPTION 'Registrar consumos antes de entregar'; END IF;
 NEW.fecha_despachado=coalesce(NEW.fecha_despachado,clock_timestamp()); END IF;
 NEW.version=OLD.version+1; NEW.updated_at=clock_timestamp(); RETURN NEW;
END $$;
CREATE TRIGGER trg_orden_estado BEFORE INSERT OR UPDATE ON ordenes FOR EACH ROW EXECUTE FUNCTION fn_orden_estado();
CREATE FUNCTION fn_detalle_editable() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_id bigint;o ordenes%ROWTYPE;v_receta text; BEGIN
 v_id=CASE WHEN TG_OP='DELETE' THEN OLD.orden_id ELSE NEW.orden_id END;
 IF TG_OP='UPDATE' AND (NEW.orden_id,NEW.sucursal_id) IS DISTINCT FROM (OLD.orden_id,OLD.sucursal_id) THEN RAISE EXCEPTION 'No mover una linea de orden'; END IF;
 UPDATE ordenes SET version=version+1 WHERE id=v_id RETURNING * INTO STRICT o;
 IF o.estado_cuenta<>'ABIERTA' OR EXISTS(SELECT 1 FROM orden_pagos WHERE orden_id=o.id) THEN RAISE EXCEPTION 'No editar una orden pagada, parcialmente pagada o cerrada'; END IF;
 IF TG_OP<>'INSERT' AND EXISTS(SELECT 1 FROM orden_consumos WHERE orden_detalle_id=OLD.id) THEN RAISE EXCEPTION 'Linea consumida inmutable'; END IF;
 IF TG_OP='INSERT' OR (TG_OP='UPDATE' AND NEW.receta_id<>OLD.receta_id) THEN
 SELECT estado INTO STRICT v_receta FROM recetas WHERE id=NEW.receta_id FOR SHARE;
 IF v_receta<>'PUBLICADA' THEN RAISE EXCEPTION 'Seleccionar una receta publicada'; END IF;
 END IF;
 IF TG_OP<>'DELETE' AND NEW.descuento>0 THEN
 PERFORM fn_exigir_permiso(NEW.usuario_autorizo_descuento_id,NEW.sucursal_id,'AUTORIZAR_DESCUENTO'); END IF;
 IF TG_OP='DELETE' THEN RETURN OLD; END IF; RETURN NEW;
END $$;
CREATE TRIGGER trg_detalle_editable BEFORE INSERT OR UPDATE OR DELETE ON orden_detalles FOR EACH ROW EXECUTE FUNCTION fn_detalle_editable();
CREATE FUNCTION fn_modificador_elegido() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE d orden_detalles%ROWTYPE;o ordenes%ROWTYPE; BEGIN
 SELECT * INTO STRICT d FROM orden_detalles WHERE id=NEW.orden_detalle_id FOR UPDATE;
 SELECT * INTO STRICT o FROM ordenes WHERE id=d.orden_id FOR UPDATE;
 IF o.estado_cuenta<>'ABIERTA' OR EXISTS(SELECT 1 FROM orden_pagos WHERE orden_id=o.id)
 OR EXISTS(SELECT 1 FROM orden_consumos WHERE orden_detalle_id=d.id) THEN RAISE EXCEPTION 'No agregar modificadores despues de cobrar o consumir'; END IF;
 IF NOT EXISTS(SELECT 1 FROM producto_modificadores WHERE producto_id=d.producto_id AND modificador_id=NEW.modificador_id) THEN RAISE EXCEPTION 'Modificador no permitido para este producto'; END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_modificador_elegido BEFORE INSERT ON orden_detalle_modificadores FOR EACH ROW EXECUTE FUNCTION fn_modificador_elegido();
CREATE FUNCTION fn_copiar_modificador() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 INSERT INTO orden_modificador_insumos(seleccion_id,insumo_id,cantidad_delta_aplicada)
 SELECT NEW.id,insumo_id,cantidad_delta FROM modificador_insumos WHERE modificador_id=NEW.modificador_id;
 RETURN NULL;
END $$;
CREATE TRIGGER trg_copiar_modificador AFTER INSERT ON orden_detalle_modificadores FOR EACH ROW EXECUTE FUNCTION fn_copiar_modificador();

CREATE FUNCTION fn_validar_total_orden() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_id bigint;v v_totales_orden%ROWTYPE; BEGIN
 IF TG_TABLE_NAME='ordenes' THEN v_id=NEW.id;
 ELSIF TG_OP='DELETE' THEN v_id=OLD.orden_id;
 ELSE v_id=NEW.orden_id; END IF;
 SELECT * INTO v FROM v_totales_orden WHERE orden_id=v_id;
 IF v.venta_productos<0 OR v.total_cobrado>v.total_cliente THEN RAISE EXCEPTION 'Descuentos o pagos superan el importe de la orden %',v_id; END IF;
 RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER ct_total_orden AFTER INSERT OR UPDATE ON ordenes DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION fn_validar_total_orden();
CREATE CONSTRAINT TRIGGER ct_total_detalle AFTER INSERT OR UPDATE OR DELETE ON orden_detalles DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION fn_validar_total_orden();

CREATE FUNCTION fn_pago() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE o ordenes%ROWTYPE;v v_totales_orden%ROWTYPE; BEGIN
 PERFORM fn_turno_abierto(NEW.turno_caja_id,NEW.sucursal_id);
 PERFORM fn_exigir_permiso(NEW.usuario_id,NEW.sucursal_id,'COBRAR_ORDEN');
 UPDATE ordenes SET version=version+1 WHERE id=NEW.orden_id AND sucursal_id=NEW.sucursal_id RETURNING * INTO STRICT o;
 IF o.estado_cuenta<>'ABIERTA' THEN RAISE EXCEPTION 'La cuenta no admite cobros'; END IF;
 IF EXISTS(SELECT 1 FROM canales_venta WHERE id=o.canal_venta_id AND es_delivery)
 AND NOT EXISTS(SELECT 1 FROM orden_entregas WHERE orden_id=o.id) THEN RAISE EXCEPTION 'Registrar destinatario y direccion de delivery antes de cobrar'; END IF;
 SELECT * INTO STRICT v FROM v_totales_orden WHERE orden_id=o.id;
 IF NOT EXISTS(SELECT 1 FROM orden_detalles WHERE orden_id=o.id) OR v.total_cliente<=0
 OR v.total_cobrado+NEW.monto_pagado>v.total_cliente THEN RAISE EXCEPTION 'Cobro supera el saldo o la orden esta vacia'; END IF;
 SELECT tipo_agrupacion INTO STRICT NEW.tipo_agrupacion FROM formas_pago WHERE id=NEW.forma_pago_id AND activo;
 IF NEW.tipo_agrupacion<>'EFECTIVO' AND nullif(btrim(NEW.referencia_transaccion),'') IS NULL THEN RAISE EXCEPTION 'El pago digital requiere referencia'; END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_pago BEFORE INSERT ON orden_pagos FOR EACH ROW EXECUTE FUNCTION fn_pago();
CREATE FUNCTION fn_devolucion() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE p orden_pagos%ROWTYPE;v_devuelto numeric;v_saldo numeric; BEGIN
 PERFORM fn_turno_abierto(NEW.turno_caja_id,NEW.sucursal_id);
 PERFORM fn_exigir_permiso(NEW.usuario_autorizo_id,NEW.sucursal_id,'AUTORIZAR_DEVOLUCION');
 SELECT * INTO STRICT p FROM orden_pagos WHERE id=NEW.pago_id AND sucursal_id=NEW.sucursal_id;
 UPDATE ordenes SET version=version+1 WHERE id=p.orden_id;
 SELECT coalesce(sum(monto),0) INTO v_devuelto FROM devoluciones_pago WHERE pago_id=p.id;
 IF v_devuelto+NEW.monto>p.monto_pagado THEN RAISE EXCEPTION 'Devolucion supera lo cobrado en este pago'; END IF;
 SELECT tipo_agrupacion INTO STRICT NEW.tipo_agrupacion FROM formas_pago WHERE id=NEW.forma_pago_id AND activo;
 IF NEW.tipo_agrupacion='EFECTIVO' THEN
 SELECT monto_esperado INTO v_saldo FROM v_saldos_turno_medios WHERE turno_caja_id=NEW.turno_caja_id AND tipo_agrupacion='EFECTIVO';
 IF v_saldo<NEW.monto THEN RAISE EXCEPTION 'Caja sin efectivo suficiente para devolver'; END IF;
 ELSIF nullif(btrim(NEW.referencia_transaccion),'') IS NULL THEN RAISE EXCEPTION 'Devolucion digital requiere referencia'; END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_devolucion BEFORE INSERT ON devoluciones_pago FOR EACH ROW EXECUTE FUNCTION fn_devolucion();
CREATE FUNCTION fn_movimiento_caja() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_saldo numeric;g gastos_operativos%ROWTYPE; BEGIN
 PERFORM fn_turno_abierto(NEW.turno_caja_id,NEW.sucursal_id);
 IF NEW.tipo<>'INGRESO_EXTRA' THEN
 PERFORM fn_exigir_permiso(NEW.usuario_autorizo_id,NEW.sucursal_id,'AUTORIZAR_RETIRO');
 SELECT monto_esperado INTO v_saldo FROM v_saldos_turno_medios WHERE turno_caja_id=NEW.turno_caja_id AND tipo_agrupacion='EFECTIVO';
 IF v_saldo<NEW.monto THEN RAISE EXCEPTION 'Caja sin efectivo suficiente'; END IF; END IF;
 IF NEW.gasto_id IS NOT NULL THEN
 SELECT * INTO STRICT g FROM gastos_operativos WHERE id=NEW.gasto_id;
 IF g.medio_desembolso<>'CAJA' OR g.monto<>NEW.monto OR g.sucursal_id<>NEW.sucursal_id THEN RAISE EXCEPTION 'Gasto y egreso de caja no coinciden'; END IF; END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_movimiento_caja BEFORE INSERT ON movimientos_caja FOR EACH ROW EXECUTE FUNCTION fn_movimiento_caja();
CREATE FUNCTION fn_autorizar_gasto() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 PERFORM fn_exigir_permiso(NEW.usuario_autorizo_id,NEW.sucursal_id,'AUTORIZAR_RETIRO');
 RETURN NEW;
END $$;
CREATE TRIGGER trg_autorizar_gasto BEFORE INSERT ON gastos_operativos FOR EACH ROW EXECUTE FUNCTION fn_autorizar_gasto();
CREATE FUNCTION fn_arqueo_editable() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_turno bigint;v_sucursal bigint; BEGIN
 v_turno=CASE WHEN TG_OP='DELETE' THEN OLD.turno_caja_id ELSE NEW.turno_caja_id END;
 SELECT sucursal_id INTO STRICT v_sucursal FROM turnos_caja WHERE id=v_turno;
 IF pg_trigger_depth()<2 THEN
 PERFORM fn_turno_abierto(v_turno,v_sucursal);
 IF TG_OP<>'DELETE' AND NEW.monto_esperado IS NOT NULL THEN RAISE EXCEPTION 'El esperado lo calcula el cierre'; END IF;
 IF TG_OP='UPDATE' AND (NEW.turno_caja_id,NEW.tipo_agrupacion) IS DISTINCT FROM (OLD.turno_caja_id,OLD.tipo_agrupacion) THEN RAISE EXCEPTION 'No mover un conteo'; END IF;
 END IF;
 IF TG_OP='DELETE' THEN RETURN OLD; END IF; RETURN NEW;
END $$;
CREATE TRIGGER trg_arqueo_editable BEFORE INSERT OR UPDATE OR DELETE ON arqueos_medios_pago FOR EACH ROW EXECUTE FUNCTION fn_arqueo_editable();
CREATE FUNCTION fn_cerrar_turno() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF TG_OP='INSERT' THEN IF NEW.estado<>'ABIERTO' THEN RAISE EXCEPTION 'Crear turno abierto'; END IF;
 PERFORM fn_exigir_permiso(NEW.usuario_id,NEW.sucursal_id,'ABRIR_TURNO_CAJA'); RETURN NEW; END IF;
 IF (NEW.id,NEW.sucursal_id,NEW.caja_id,NEW.usuario_id,NEW.fecha_apertura,NEW.monto_apertura)
 IS DISTINCT FROM (OLD.id,OLD.sucursal_id,OLD.caja_id,OLD.usuario_id,OLD.fecha_apertura,OLD.monto_apertura) THEN RAISE EXCEPTION 'Datos de apertura inmutables'; END IF;
 IF OLD.estado='ABIERTO' AND NEW.estado='CERRADO' THEN
 PERFORM fn_exigir_permiso(NEW.usuario_cerro_id,NEW.sucursal_id,'CERRAR_TURNO_CAJA');
 IF (SELECT count(*) FROM arqueos_medios_pago WHERE turno_caja_id=OLD.id)<>4 THEN RAISE EXCEPTION 'Declarar EFECTIVO, QR, TARJETA y OTRO, incluso si son cero'; END IF;
 UPDATE arqueos_medios_pago a SET monto_esperado=s.monto_esperado FROM v_saldos_turno_medios s
 WHERE a.turno_caja_id=OLD.id AND s.turno_caja_id=a.turno_caja_id AND s.tipo_agrupacion=a.tipo_agrupacion;
 NEW.fecha_cierre=clock_timestamp();
 ELSIF OLD.estado='CERRADO' AND NEW.estado='AUDITADO' THEN
 PERFORM fn_exigir_permiso(NEW.usuario_audito_id,NEW.sucursal_id,'AUDITAR_ARQUEO');
 IF (to_jsonb(NEW)-ARRAY['estado','usuario_audito_id','fecha_auditoria'])
 IS DISTINCT FROM (to_jsonb(OLD)-ARRAY['estado','usuario_audito_id','fecha_auditoria']) THEN RAISE EXCEPTION 'La auditoria no modifica el cierre'; END IF;
 NEW.fecha_auditoria=clock_timestamp();
 ELSIF OLD.estado<>'ABIERTO' OR NEW.estado<>OLD.estado THEN RAISE EXCEPTION 'Transicion de turno invalida';
 END IF; RETURN NEW;
END $$;
CREATE TRIGGER trg_cerrar_turno BEFORE INSERT OR UPDATE ON turnos_caja FOR EACH ROW EXECUTE FUNCTION fn_cerrar_turno();

CREATE FUNCTION fn_entrega_editable() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE o ordenes%ROWTYPE; BEGIN
 SELECT * INTO STRICT o FROM ordenes WHERE id=NEW.orden_id FOR UPDATE;
 IF NOT EXISTS(SELECT 1 FROM canales_venta WHERE id=o.canal_venta_id AND es_delivery) OR o.modalidad<>'PARA_LLEVAR' THEN RAISE EXCEPTION 'La orden no es delivery'; END IF;
 IF TG_OP='INSERT' AND EXISTS(SELECT 1 FROM orden_pagos WHERE orden_id=o.id) THEN RAISE EXCEPTION 'Registrar envio antes de cobrar'; END IF;
 IF TG_OP='UPDATE' THEN
 IF (NEW.orden_id,NEW.sucursal_id,NEW.integracion_id,NEW.codigo_pedido_externo) IS DISTINCT FROM
 (OLD.orden_id,OLD.sucursal_id,OLD.integracion_id,OLD.codigo_pedido_externo) THEN RAISE EXCEPTION 'Identidad de entrega inmutable'; END IF;
 IF EXISTS(SELECT 1 FROM orden_pagos WHERE orden_id=o.id) AND
 (to_jsonb(NEW)-ARRAY['estado','repartidor_id','fecha_salida','fecha_entrega']) IS DISTINCT FROM
 (to_jsonb(OLD)-ARRAY['estado','repartidor_id','fecha_salida','fecha_entrega']) THEN RAISE EXCEPTION 'Datos de envio congelados al cobrar'; END IF;
 END IF; RETURN NEW;
END $$;
CREATE TRIGGER trg_entrega_editable BEFORE INSERT OR UPDATE ON orden_entregas FOR EACH ROW EXECUTE FUNCTION fn_entrega_editable();
CREATE CONSTRAINT TRIGGER ct_total_entrega AFTER INSERT OR UPDATE ON orden_entregas DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION fn_validar_total_orden();
CREATE FUNCTION fn_liquidacion_total() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_id bigint;v_total numeric;v_recibido numeric; BEGIN
 IF TG_TABLE_NAME='delivery_liquidaciones' THEN v_id=NEW.id;
 ELSIF TG_OP='DELETE' THEN v_id=OLD.liquidacion_id;
 ELSE v_id=NEW.liquidacion_id; END IF;
 SELECT importe_recibido INTO v_recibido FROM delivery_liquidaciones WHERE id=v_id FOR UPDATE;
 SELECT coalesce(sum(importe_neto),0) INTO v_total FROM delivery_liquidacion_detalles WHERE liquidacion_id=v_id;
 IF v_total<>v_recibido THEN RAISE EXCEPTION 'Liquidacion no cuadra: recibido %, detalles %',v_recibido,v_total; END IF;
 RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER ct_liquidacion AFTER INSERT OR UPDATE ON delivery_liquidaciones DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION fn_liquidacion_total();
CREATE CONSTRAINT TRIGGER ct_liquidacion_detalles AFTER INSERT OR UPDATE OR DELETE ON delivery_liquidacion_detalles DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION fn_liquidacion_total();

-- 12. TRANSFORMACION CRUDO -> COCIDO Y DESPACHO CON COSTO CONGELADO.
CREATE FUNCTION fn_tanda_consumo_editable() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_id bigint;v_estado text; BEGIN
 v_id=CASE WHEN TG_OP='DELETE' THEN OLD.tanda_id ELSE NEW.tanda_id END;
 IF TG_OP='UPDATE' AND pg_trigger_depth()>=2 AND
 (to_jsonb(NEW)-'costo_unitario_aplicado')=(to_jsonb(OLD)-'costo_unitario_aplicado') THEN RETURN NEW; END IF;
 IF TG_OP='UPDATE' AND (NEW.tanda_id,NEW.sucursal_id) IS DISTINCT FROM (OLD.tanda_id,OLD.sucursal_id) THEN RAISE EXCEPTION 'No mover insumos entre tandas'; END IF;
 SELECT estado INTO STRICT v_estado FROM tandas_spiedo WHERE id=v_id FOR UPDATE;
 IF v_estado<>'BORRADOR' THEN RAISE EXCEPTION 'Consumos de tanda iniciada inmutables'; END IF;
 IF TG_OP='DELETE' THEN RETURN OLD; END IF; RETURN NEW;
END $$;
CREATE TRIGGER trg_tanda_consumo_editable BEFORE INSERT OR UPDATE OR DELETE ON tanda_consumos FOR EACH ROW EXECUTE FUNCTION fn_tanda_consumo_editable();
CREATE FUNCTION fn_tanda_estado() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_crudo insumos%ROWTYPE;v_cocido insumos%ROWTYPE; BEGIN
 IF TG_OP='INSERT' THEN
 IF NEW.estado<>'BORRADOR' OR NEW.pollos_listos_para_venta<>0 OR NEW.pollos_vendidos<>0 OR NEW.pollos_mermados<>0 THEN RAISE EXCEPTION 'Crear tanda en borrador y sin produccion'; END IF;
 SELECT * INTO STRICT v_crudo FROM insumos WHERE id=NEW.insumo_pollo_crudo_id;
 SELECT * INTO STRICT v_cocido FROM insumos WHERE id=NEW.insumo_pollo_cocido_id;
 IF v_crudo.naturaleza<>'CRUDO' OR NOT v_cocido.controla_tandas OR v_crudo.unidad_medida_id<>v_cocido.unidad_medida_id THEN
 RAISE EXCEPTION 'Definir crudo y elaborado controlado por tanda en la misma unidad base (pollo equivalente)'; END IF;
 RETURN NEW; END IF;
 IF pg_trigger_depth()>=2 AND (to_jsonb(NEW)-ARRAY['pollos_vendidos','pollos_mermados'])=
 (to_jsonb(OLD)-ARRAY['pollos_vendidos','pollos_mermados']) THEN RETURN NEW; END IF;
 IF (NEW.pollos_vendidos,NEW.pollos_mermados) IS DISTINCT FROM (OLD.pollos_vendidos,OLD.pollos_mermados) THEN
 RAISE EXCEPTION 'Los contadores se calculan desde despachos y mermas'; END IF;
 IF OLD.estado<>'BORRADOR' AND (to_jsonb(NEW)-ARRAY['estado','pollos_listos_para_venta','hora_real_finalizado'])
 IS DISTINCT FROM (to_jsonb(OLD)-ARRAY['estado','pollos_listos_para_venta','hora_real_finalizado']) THEN RAISE EXCEPTION 'Datos de carga inmutables desde inicio'; END IF;
 IF OLD.estado='BORRADOR' AND NEW.estado='EN_FUEGO' THEN
 PERFORM fn_exigir_permiso(NEW.usuario_spiedero_id,NEW.sucursal_id,'GESTIONAR_TANDAS_SPIEDO');
 IF NOT EXISTS(SELECT 1 FROM tanda_consumos WHERE tanda_id=NEW.id AND insumo_id=NEW.insumo_pollo_crudo_id AND cantidad=NEW.total_pollos_crudos_cargados) THEN
 RAISE EXCEPTION 'El consumo de crudo debe coincidir con la carga'; END IF;
 IF NEW.total_pollos_crudos_cargados>NEW.espadas_cargadas*NEW.pollos_por_espada THEN RAISE EXCEPTION 'Carga supera capacidad declarada'; END IF;
 NEW.hora_inicio_fuego=coalesce(NEW.hora_inicio_fuego,clock_timestamp());
 IF NEW.pollos_listos_para_venta<>0 THEN RAISE EXCEPTION 'No declarar produccion lista al iniciar'; END IF;
 ELSIF OLD.estado='EN_FUEGO' AND NEW.estado='LISTO_DESPACHO' THEN
 IF NEW.pollos_listos_para_venta<=0 THEN RAISE EXCEPTION 'Declarar produccion obtenida'; END IF;
 NEW.hora_real_finalizado=coalesce(NEW.hora_real_finalizado,clock_timestamp());
 ELSIF OLD.estado='LISTO_DESPACHO' AND NEW.estado='CERRADO' THEN
 IF NEW.pollos_listos_para_venta<>OLD.pollos_listos_para_venta OR
 NEW.pollos_vendidos+NEW.pollos_mermados<>NEW.pollos_listos_para_venta THEN RAISE EXCEPTION 'Cerrar solamente cuando la tanda este agotada o mermada'; END IF;
 ELSIF NEW.estado<>OLD.estado OR OLD.estado<>'BORRADOR' THEN RAISE EXCEPTION 'Transicion de tanda invalida'; END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_tanda_estado BEFORE INSERT OR UPDATE ON tandas_spiedo FOR EACH ROW EXECUTE FUNCTION fn_tanda_estado();
CREATE FUNCTION fn_tanda_movimientos() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE c tanda_consumos%ROWTYPE;v_costo numeric; BEGIN
 IF OLD.estado='BORRADOR' AND NEW.estado='EN_FUEGO' THEN
 FOR c IN SELECT * FROM tanda_consumos WHERE tanda_id=NEW.id ORDER BY insumo_id LOOP
 SELECT costo_unitario_promedio INTO STRICT v_costo FROM inventario_sucursal
 WHERE sucursal_id=NEW.sucursal_id AND insumo_id=c.insumo_id FOR UPDATE;
 UPDATE tanda_consumos SET costo_unitario_aplicado=v_costo WHERE id=c.id;
 INSERT INTO movimientos_inventario(sucursal_id,insumo_id,usuario_id,tipo_movimiento,cantidad,costo_unitario_aplicado,tanda_consumo_id,motivo,clave_idempotencia)
 VALUES(NEW.sucursal_id,c.insumo_id,NEW.usuario_spiedero_id,'CONSUMO_PRODUCCION',c.cantidad,v_costo,c.id,'Carga tanda '||NEW.numero_tanda,gen_random_uuid());
 END LOOP;
 ELSIF OLD.estado='EN_FUEGO' AND NEW.estado='LISTO_DESPACHO' THEN
 SELECT round(sum(cantidad*costo_unitario_aplicado)/NEW.pollos_listos_para_venta,6) INTO v_costo FROM tanda_consumos WHERE tanda_id=NEW.id;
 INSERT INTO movimientos_inventario(sucursal_id,insumo_id,usuario_id,tipo_movimiento,cantidad,costo_unitario_aplicado,tanda_salida_id,motivo,clave_idempotencia)
 VALUES(NEW.sucursal_id,NEW.insumo_pollo_cocido_id,NEW.usuario_spiedero_id,'SALIDA_PRODUCCION',NEW.pollos_listos_para_venta,v_costo,NEW.id,'Produccion tanda '||NEW.numero_tanda,gen_random_uuid());
 END IF; RETURN NULL;
END $$;
CREATE TRIGGER trg_tanda_movimientos AFTER UPDATE ON tandas_spiedo FOR EACH ROW EXECUTE FUNCTION fn_tanda_movimientos();

CREATE FUNCTION fn_consumo_venta() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE d orden_detalles%ROWTYPE;o ordenes%ROWTYPE; BEGIN
 SELECT * INTO STRICT d FROM orden_detalles WHERE id=NEW.orden_detalle_id;
 SELECT * INTO STRICT o FROM ordenes WHERE id=d.orden_id FOR UPDATE;
 IF o.estado_cuenta='CANCELADA' OR o.estado_comanda='ENTREGADO' THEN RAISE EXCEPTION 'Registrar consumo antes de entregar o cancelar'; END IF;
 PERFORM fn_exigir_permiso(NEW.usuario_id,NEW.sucursal_id,'OPERAR_INVENTARIO');
 IF EXISTS(SELECT 1 FROM tandas_spiedo WHERE insumo_pollo_crudo_id=NEW.insumo_id AND sucursal_id=NEW.sucursal_id) THEN
 RAISE EXCEPTION 'La venta consume pollo cocido; el crudo ya se desconto en produccion'; END IF;
 SELECT costo_unitario_promedio INTO STRICT NEW.costo_unitario_aplicado FROM inventario_sucursal
 WHERE sucursal_id=NEW.sucursal_id AND insumo_id=NEW.insumo_id FOR UPDATE;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_consumo_venta BEFORE INSERT ON orden_consumos FOR EACH ROW EXECUTE FUNCTION fn_consumo_venta();
CREATE FUNCTION fn_consumo_kardex() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 INSERT INTO movimientos_inventario(sucursal_id,insumo_id,usuario_id,tipo_movimiento,cantidad,costo_unitario_aplicado,orden_consumo_id,motivo,clave_idempotencia)
 VALUES(NEW.sucursal_id,NEW.insumo_id,NEW.usuario_id,'CONSUMO_VENTA_RECETA',NEW.cantidad,NEW.costo_unitario_aplicado,NEW.id,'Consumo detalle '||NEW.orden_detalle_id,gen_random_uuid());
 RETURN NULL;
END $$;
CREATE TRIGGER trg_consumo_kardex AFTER INSERT ON orden_consumos FOR EACH ROW EXECUTE FUNCTION fn_consumo_kardex();
CREATE FUNCTION fn_despachar_tanda() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_consumo numeric;v_asignado numeric; BEGIN
 SELECT cantidad INTO STRICT v_consumo FROM orden_consumos WHERE id=NEW.consumo_id FOR UPDATE;
 SELECT coalesce(sum(cantidad),0) INTO v_asignado FROM tanda_despachos WHERE consumo_id=NEW.consumo_id;
 IF v_asignado+NEW.cantidad>v_consumo THEN RAISE EXCEPTION 'Despachos superan el consumo'; END IF;
 UPDATE tandas_spiedo SET pollos_vendidos=pollos_vendidos+NEW.cantidad
 WHERE id=NEW.tanda_id AND sucursal_id=NEW.sucursal_id AND insumo_pollo_cocido_id=NEW.insumo_id
 AND estado='LISTO_DESPACHO' AND pollos_listos_para_venta-pollos_vendidos-pollos_mermados>=NEW.cantidad;
 IF NOT FOUND THEN RAISE EXCEPTION 'Tanda no disponible o cantidad insuficiente'; END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER trg_despachar_tanda BEFORE INSERT ON tanda_despachos FOR EACH ROW EXECUTE FUNCTION fn_despachar_tanda();
CREATE FUNCTION fn_validar_asignacion_tandas() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE v_id bigint;c orden_consumos%ROWTYPE;v_suma numeric; BEGIN
 IF TG_TABLE_NAME='orden_consumos' THEN v_id=NEW.id; ELSE v_id=NEW.consumo_id; END IF;
 SELECT * INTO STRICT c FROM orden_consumos WHERE id=v_id;
 IF EXISTS(SELECT 1 FROM insumos WHERE id=c.insumo_id AND controla_tandas) THEN
 SELECT coalesce(sum(cantidad),0) INTO v_suma FROM tanda_despachos WHERE consumo_id=c.id;
 IF v_suma<>c.cantidad THEN RAISE EXCEPTION 'El consumo % requiere asignar exactamente % a sus tandas',c.id,c.cantidad; END IF; END IF;
 RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER ct_consumo_tandas AFTER INSERT ON orden_consumos DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION fn_validar_asignacion_tandas();
CREATE CONSTRAINT TRIGGER ct_despacho_tandas AFTER INSERT ON tanda_despachos DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION fn_validar_asignacion_tandas();

-- Ejecutar esta funcion UNA vez por detalle: receta + modificadores aplicados.
-- Asigna automaticamente pollo cocido a tandas disponibles, primero las antiguas.
CREATE FUNCTION fn_consumir_detalle(p_detalle bigint,p_usuario bigint) RETURNS void LANGUAGE plpgsql AS $$
DECLARE d orden_detalles%ROWTYPE;o ordenes%ROWTYPE;r record;t record;v_consumo bigint;v_falta numeric;v_tomar numeric; BEGIN
 SELECT * INTO STRICT d FROM orden_detalles WHERE id=p_detalle;
 SELECT * INTO STRICT o FROM ordenes WHERE id=d.orden_id FOR UPDATE;
 IF EXISTS(SELECT 1 FROM orden_consumos WHERE orden_detalle_id=p_detalle) THEN RAISE EXCEPTION 'Detalle ya consumido'; END IF;
 SET CONSTRAINTS ct_consumo_tandas,ct_despacho_tandas DEFERRED;
 FOR r IN
 SELECT insumo_id,round(sum(q)*d.cantidad,6) cantidad FROM (
 SELECT re.insumo_id,re.cantidad_bruta q FROM recetas_escandallo re
 WHERE re.receta_id=d.receta_id AND re.aplica_modalidad IN ('TODAS',o.modalidad)
 UNION ALL
 SELECT mi.insumo_id,mi.cantidad_delta_aplicada FROM orden_modificador_insumos mi
 JOIN orden_detalle_modificadores m ON m.id=mi.seleccion_id WHERE m.orden_detalle_id=d.id
 ) s GROUP BY insumo_id ORDER BY insumo_id LOOP
 IF r.cantidad<0 THEN RAISE EXCEPTION 'Modificadores generan consumo negativo'; END IF;
 IF r.cantidad=0 THEN CONTINUE; END IF;
 INSERT INTO orden_consumos(orden_detalle_id,sucursal_id,insumo_id,usuario_id,cantidad,costo_unitario_aplicado,origen)
 VALUES(d.id,d.sucursal_id,r.insumo_id,p_usuario,r.cantidad,0,'RECETA') RETURNING id INTO v_consumo;
 IF EXISTS(SELECT 1 FROM insumos WHERE id=r.insumo_id AND controla_tandas) THEN
 v_falta=r.cantidad;
 FOR t IN SELECT * FROM tandas_spiedo WHERE sucursal_id=d.sucursal_id AND insumo_pollo_cocido_id=r.insumo_id
 AND estado='LISTO_DESPACHO' AND pollos_listos_para_venta>pollos_vendidos+pollos_mermados ORDER BY hora_real_finalizado,id FOR UPDATE LOOP
 v_tomar=least(v_falta,t.pollos_listos_para_venta-t.pollos_vendidos-t.pollos_mermados);
 INSERT INTO tanda_despachos(consumo_id,tanda_id,sucursal_id,insumo_id,cantidad) VALUES(v_consumo,t.id,d.sucursal_id,r.insumo_id,v_tomar);
 v_falta=v_falta-v_tomar; EXIT WHEN v_falta=0;
 END LOOP;
 IF v_falta<>0 THEN RAISE EXCEPTION 'No hay produccion disponible para cubrir el detalle'; END IF;
 END IF;
 END LOOP;
 IF NOT EXISTS(SELECT 1 FROM orden_consumos WHERE orden_detalle_id=d.id) THEN RAISE EXCEPTION 'Receta sin consumo aplicable'; END IF;
 SET CONSTRAINTS ct_consumo_tandas,ct_despacho_tandas IMMEDIATE;
END $$;

CREATE FUNCTION fn_merma() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE c orden_consumos%ROWTYPE;v_orden bigint;v_mermado numeric; BEGIN
 PERFORM fn_exigir_permiso(NEW.usuario_id,NEW.sucursal_id,'REGISTRAR_MERMA');
 IF NEW.orden_cancelada_id IS NOT NULL AND NOT EXISTS(SELECT 1 FROM ordenes
 WHERE id=NEW.orden_cancelada_id AND sucursal_id=NEW.sucursal_id AND estado_cuenta='CANCELADA') THEN RAISE EXCEPTION 'La orden de origen no esta cancelada'; END IF;
 IF NEW.tratamiento_stock='YA_CONSUMIDO' THEN
 SELECT * INTO STRICT c FROM orden_consumos WHERE id=NEW.consumo_venta_id FOR UPDATE;
 SELECT orden_id INTO v_orden FROM orden_detalles WHERE id=c.orden_detalle_id;
 IF v_orden<>NEW.orden_cancelada_id THEN RAISE EXCEPTION 'Consumo no pertenece a la orden cancelada'; END IF;
 SELECT coalesce(sum(cantidad),0) INTO v_mermado FROM registro_mermas WHERE consumo_venta_id=c.id;
 IF v_mermado+NEW.cantidad>c.cantidad THEN RAISE EXCEPTION 'Merma supera consumo original'; END IF;
 IF NEW.tanda_spiedo_id IS NOT NULL THEN RAISE EXCEPTION 'La tanda ya fue contabilizada en el despacho original'; END IF;
 NEW.costo_unitario=c.costo_unitario_aplicado;
 ELSE
 SELECT costo_unitario_promedio INTO STRICT NEW.costo_unitario FROM inventario_sucursal
 WHERE sucursal_id=NEW.sucursal_id AND insumo_id=NEW.insumo_id FOR UPDATE;
 IF EXISTS(SELECT 1 FROM insumos WHERE id=NEW.insumo_id AND controla_tandas) AND NEW.tanda_spiedo_id IS NULL THEN RAISE EXCEPTION 'La merma de cocido requiere tanda'; END IF;
 IF NEW.tanda_spiedo_id IS NOT NULL THEN
 UPDATE tandas_spiedo SET pollos_mermados=pollos_mermados+NEW.cantidad
 WHERE id=NEW.tanda_spiedo_id AND estado='LISTO_DESPACHO' AND pollos_listos_para_venta-pollos_vendidos-pollos_mermados>=NEW.cantidad;
 IF NOT FOUND THEN RAISE EXCEPTION 'Tanda insuficiente para registrar merma'; END IF; END IF;
 END IF; RETURN NEW;
END $$;
CREATE TRIGGER trg_merma BEFORE INSERT ON registro_mermas FOR EACH ROW EXECUTE FUNCTION fn_merma();
CREATE FUNCTION fn_merma_kardex() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF NEW.tratamiento_stock='DESCONTAR' THEN
 INSERT INTO movimientos_inventario(sucursal_id,insumo_id,usuario_id,tipo_movimiento,cantidad,costo_unitario_aplicado,merma_id,motivo,clave_idempotencia)
 VALUES(NEW.sucursal_id,NEW.insumo_id,NEW.usuario_id,'MERMA',NEW.cantidad,NEW.costo_unitario,NEW.id,NEW.observacion_motivo,gen_random_uuid());
 END IF; RETURN NULL;
END $$;
CREATE TRIGGER trg_merma_kardex AFTER INSERT ON registro_mermas FOR EACH ROW EXECUTE FUNCTION fn_merma_kardex();

-- Cancelar comida consumida exige dejar constancia completa de su perdida.
CREATE FUNCTION fn_cancelacion_con_merma() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN
 IF NEW.estado_cuenta='CANCELADA' AND EXISTS(
 SELECT 1 FROM orden_consumos c JOIN orden_detalles d ON d.id=c.orden_detalle_id
 WHERE d.orden_id=NEW.id AND c.cantidad<>(SELECT coalesce(sum(m.cantidad),0)
 FROM registro_mermas m WHERE m.consumo_venta_id=c.id AND m.orden_cancelada_id=NEW.id)) THEN
 RAISE EXCEPTION 'Cancelacion preparada sin registro completo de merma: use fn_cancelar_orden'; END IF;
 RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER ct_cancelacion_merma AFTER UPDATE ON ordenes
 DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION fn_cancelacion_con_merma();
CREATE FUNCTION fn_cancelar_orden(p_orden bigint,p_usuario bigint,p_motivo text) RETURNS void LANGUAGE plpgsql AS $$
DECLARE c orden_consumos%ROWTYPE;o ordenes%ROWTYPE;v_tipo bigint; BEGIN
 SELECT * INTO STRICT o FROM ordenes WHERE id=p_orden FOR UPDATE;
 SELECT id INTO STRICT v_tipo FROM tipos_merma WHERE codigo='CANCELACION';
 SET CONSTRAINTS ct_cancelacion_merma DEFERRED;
 UPDATE ordenes SET estado_cuenta='CANCELADA',estado_comanda='CANCELADO',
 usuario_cancelo_id=p_usuario,motivo_cancelacion=p_motivo,fecha_cancelacion=clock_timestamp() WHERE id=o.id;
 FOR c IN SELECT oc.* FROM orden_consumos oc JOIN orden_detalles d ON d.id=oc.orden_detalle_id WHERE d.orden_id=o.id LOOP
 INSERT INTO registro_mermas(sucursal_id,usuario_id,insumo_id,tipo_merma_id,orden_cancelada_id,cantidad,costo_unitario,
 tratamiento_stock,observacion_motivo,consumo_venta_id)
 VALUES(o.sucursal_id,p_usuario,c.insumo_id,v_tipo,o.id,c.cantidad,c.costo_unitario_aplicado,'YA_CONSUMIDO',p_motivo,c.id);
 END LOOP;
 SET CONSTRAINTS ct_cancelacion_merma IMMEDIATE;
END $$;

-- 13. INMUTABILIDAD Y AUDITORIA AUTOMATICA.
DO $$ DECLARE t text; BEGIN
 FOREACH t IN ARRAY ARRAY['orden_pagos','devoluciones_pago','movimientos_caja','movimientos_inventario',
 'orden_consumos','tanda_despachos','registro_mermas','orden_detalle_modificadores','orden_modificador_insumos',
 'gastos_operativos','registro_eventos_auditoria','delivery_liquidaciones','delivery_liquidacion_detalles'] LOOP
 EXECUTE format('CREATE TRIGGER trg_inmutable BEFORE UPDATE OR DELETE ON %I FOR EACH ROW EXECUTE FUNCTION fn_inmutable()',t);
 END LOOP;
 FOREACH t IN ARRAY ARRAY['ordenes','orden_detalles','orden_pagos','devoluciones_pago','turnos_caja','arqueos_medios_pago',
 'movimientos_caja','compras','compra_detalles','movimientos_inventario','tandas_spiedo','tanda_consumos','orden_consumos',
 'tanda_despachos','registro_mermas','gastos_operativos','orden_entregas','delivery_liquidaciones','delivery_liquidacion_detalles',
 'usuario_sucursales','rol_permisos','productos_sucursal','recetas','recetas_escandallo','trabajos_impresion'] LOOP
 EXECUTE format('CREATE TRIGGER trg_auditoria AFTER INSERT OR UPDATE OR DELETE ON %I FOR EACH ROW EXECUTE FUNCTION fn_auditar()',t);
 END LOOP;
 FOREACH t IN ARRAY ARRAY['empresa','sucursales','usuarios','insumos','productos','productos_sucursal','clientes'] LOOP
 EXECUTE format('CREATE TRIGGER trg_updated_at BEFORE UPDATE ON %I FOR EACH ROW EXECUTE FUNCTION fn_actualizar_fecha()',t);
 END LOOP;
END $$;
-- No borrar documentos de negocio para ocultar operaciones o saltarse triggers.
DO $$ DECLARE t text; BEGIN
 FOREACH t IN ARRAY ARRAY['ordenes','compras','turnos_caja','tandas_spiedo','orden_entregas','recetas'] LOOP
 EXECUTE format('CREATE TRIGGER trg_no_borrar BEFORE DELETE ON %I FOR EACH ROW EXECUTE FUNCTION fn_inmutable()',t);
 END LOOP;
END $$;
CREATE INDEX idx_orden_sucursal_fecha ON ordenes(sucursal_id,created_at,id);
CREATE INDEX idx_orden_cocina ON ordenes(sucursal_id,estado_comanda,created_at) WHERE estado_comanda NOT IN ('ENTREGADO','CANCELADO');
CREATE INDEX idx_compras_sucursal_fecha ON compras(sucursal_id,fecha_documento);
CREATE INDEX idx_gastos_sucursal_fecha ON gastos_operativos(sucursal_id,fecha_devengo);
CREATE INDEX idx_tandas_disponibles ON tandas_spiedo(sucursal_id,insumo_pollo_cocido_id,hora_real_finalizado,id) WHERE estado='LISTO_DESPACHO';
CREATE INDEX idx_mermas_sucursal_fecha ON registro_mermas(sucursal_id,created_at);

-- 14. CATALOGOS NECESARIOS. Sin IDs fijos ni cuentas con claves publicas.
INSERT INTO roles(codigo,nombre) VALUES ('ADMIN','Propietaria / administrador'),('GERENTE','Gerente'),('CAJERO','Cajero'),('COCINA','Cocina');
INSERT INTO permisos(codigo,modulo,descripcion) VALUES
 ('CREAR_ORDEN','VENTAS','Crear ordenes'),('COBRAR_ORDEN','VENTAS','Registrar pagos'),
 ('CANCELAR_ORDEN','VENTAS','Autorizar cancelaciones'),('AUTORIZAR_DEVOLUCION','VENTAS','Autorizar devoluciones'),
 ('AUTORIZAR_DESCUENTO','VENTAS','Autorizar descuentos'),('CERRAR_TURNO_CAJA','CAJA','Declarar y cerrar turno'),
 ('ABRIR_TURNO_CAJA','CAJA','Abrir turno'),('AUDITAR_ARQUEO','CAJA','Auditar cierre ajeno'),
 ('AUTORIZAR_RETIRO','CAJA','Autorizar egresos'),('OPERAR_INVENTARIO','INVENTARIO','Registrar consumos vinculados'),
 ('AJUSTAR_INVENTARIO','INVENTARIO','Autorizar apertura y ajustes'),('REGISTRAR_MERMA','INVENTARIO','Registrar perdidas'),
 ('RECIBIR_COMPRA','COMPRAS','Recibir compras'),('GESTIONAR_TANDAS_SPIEDO','PRODUCCION','Iniciar y finalizar produccion'),
 ('VER_COSTOS_REALES','FINANZAS','Consultar costos'),('VER_MARGENES_UTILIDAD','FINANZAS','Consultar rentabilidad');
INSERT INTO rol_permisos SELECT r.id,p.id FROM roles r CROSS JOIN permisos p WHERE r.codigo='ADMIN';
INSERT INTO rol_permisos SELECT r.id,p.id FROM roles r CROSS JOIN permisos p WHERE r.codigo='GERENTE'
 AND p.codigo IN ('CREAR_ORDEN','COBRAR_ORDEN','CANCELAR_ORDEN','AUTORIZAR_DEVOLUCION','AUTORIZAR_DESCUENTO',
 'ABRIR_TURNO_CAJA','CERRAR_TURNO_CAJA','AUDITAR_ARQUEO','AUTORIZAR_RETIRO','OPERAR_INVENTARIO','AJUSTAR_INVENTARIO',
 'REGISTRAR_MERMA','RECIBIR_COMPRA','GESTIONAR_TANDAS_SPIEDO');
INSERT INTO rol_permisos SELECT r.id,p.id FROM roles r CROSS JOIN permisos p WHERE r.codigo='CAJERO'
 AND p.codigo IN ('CREAR_ORDEN','COBRAR_ORDEN','ABRIR_TURNO_CAJA','CERRAR_TURNO_CAJA');
INSERT INTO rol_permisos SELECT r.id,p.id FROM roles r CROSS JOIN permisos p WHERE r.codigo='COCINA'
 AND p.codigo IN ('OPERAR_INVENTARIO','REGISTRAR_MERMA','GESTIONAR_TANDAS_SPIEDO');
INSERT INTO unidades_medida(codigo,nombre,simbolo,permite_decimales) VALUES
 ('UNIDAD','Unidad','u',true),('KG','Kilogramo','kg',true),('LITRO','Litro','L',true),('DOCENA','Docena','doc',false);
-- UNIDAD admite fracciones para pollo equivalente (1/4=0.25); las compras
-- de pollos enteros se validan en su presentacion comercial.
INSERT INTO formas_pago(codigo,nombre,tipo_agrupacion) VALUES
 ('EFECTIVO','Efectivo','EFECTIVO'),('QR_SIMPLE','QR bancario','QR'),
 ('TARJETA_DEBITO','Tarjeta debito','TARJETA'),('TARJETA_CREDITO','Tarjeta credito','TARJETA');
INSERT INTO canales_venta(codigo,nombre,es_delivery,porcentaje_comision) VALUES
 ('SALON','Salon',false,0),('PARA_LLEVAR','Mostrador',false,0),('PEDIDOSYA','PedidosYa',true,0),('WHATSAPP_DELIVERY','Delivery directo',true,0);
-- Configurar la comision REAL del contrato de cada canal; no se supone 18%.
INSERT INTO categorias_gasto(codigo,nombre) VALUES ('ALQUILER','Alquiler'),('SERVICIOS','Servicios'),
 ('SUELDOS','Sueldos'),('MANTENIMIENTO','Mantenimiento'),('OTROS','Otros gastos operativos');
INSERT INTO tipos_merma(codigo,nombre,es_evitable) VALUES
 ('SOBRECOCCION','Sobrecoccion / resequedad',true),('QUEMADO','Producto quemado',true),
 ('PELADO','Merma de pelado',false),('CANCELACION','Alimento preparado de orden cancelada',true);

