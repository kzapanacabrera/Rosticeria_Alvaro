-- ==============================================================================
-- SISTEMA DE GESTIÓN Y PUNTO DE VENTA: SPIEDOPOS (ROSTICERÍA BETTY)
-- Motor de Base de Datos: PostgreSQL 16
-- Migración Inicial V1 Flyway sincronizada con DDL oficial
-- ==============================================================================

SET client_encoding = 'UTF8';
SET standard_conforming_strings = on;
SET check_function_bodies = false;
SET client_min_messages = warning;

CREATE EXTENSION IF NOT EXISTS "pgcrypto";

-- ==============================================================================
-- 1. ESTRUCTURA CORPORATIVA Y MULTI-SUCURSAL
-- ==============================================================================

CREATE TABLE empresa (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    razon_social VARCHAR(150) NOT NULL,
    nombre_comercial VARCHAR(150) NOT NULL,
    nit_ci VARCHAR(30) NOT NULL UNIQUE,
    direccion_legal VARCHAR(250) NOT NULL,
    telefono VARCHAR(30),
    moneda_simbolo VARCHAR(10) NOT NULL DEFAULT 'Bs',
    moneda_iso VARCHAR(5) NOT NULL DEFAULT 'BOB',
    activo BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE sucursales (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    empresa_id BIGINT NOT NULL,
    codigo VARCHAR(20) NOT NULL UNIQUE,
    nombre VARCHAR(100) NOT NULL,
    direccion VARCHAR(250) NOT NULL,
    telefono VARCHAR(30),
    es_matriz BOOLEAN NOT NULL DEFAULT FALSE,
    activa BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_sucursal_empresa FOREIGN KEY (empresa_id) 
        REFERENCES empresa(id) ON DELETE RESTRICT
);

CREATE INDEX idx_sucursales_empresa ON sucursales(empresa_id);
CREATE INDEX idx_sucursales_activa ON sucursales(activa);

-- ==============================================================================
-- 2. HARDWARE DE IMPRESIÓN TÉRMICA ESC/POS
-- ==============================================================================

CREATE TABLE impresoras_termicas (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    sucursal_id BIGINT NOT NULL,
    codigo VARCHAR(30) NOT NULL,
    nombre VARCHAR(100) NOT NULL,
    direccion_ip VARCHAR(45) NOT NULL,
    puerto_tcp INT NOT NULL DEFAULT 9100 CHECK (puerto_tcp > 0 AND puerto_tcp <= 65535),
    tipo_impresora VARCHAR(40) NOT NULL CHECK (tipo_impresora IN (
        'RECIBO_CAJA', 
        'COMANDA_COCINA', 
        'DESPACHO_DELIVERY'
    )),
    ancho_papel_mm INT NOT NULL DEFAULT 80 CHECK (ancho_papel_mm IN (58, 80)),
    caracteres_por_linea INT NOT NULL DEFAULT 48 CHECK (caracteres_por_linea IN (32, 42, 48)),
    abre_cajon_dinero BOOLEAN NOT NULL DEFAULT FALSE,
    corta_papel_automatico BOOLEAN NOT NULL DEFAULT TRUE,
    activa BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_sucursal_impresora UNIQUE (sucursal_id, codigo),
    CONSTRAINT fk_impresoras_sucursal FOREIGN KEY (sucursal_id) 
        REFERENCES sucursales(id) ON DELETE RESTRICT
);

CREATE INDEX idx_impresoras_sucursal ON impresoras_termicas(sucursal_id);
CREATE INDEX idx_impresoras_tipo ON impresoras_termicas(tipo_impresora, activa);

-- ==============================================================================
-- 3. SEGURIDAD Y PRIVACIDAD FINANCIERA (RBAC)
-- ==============================================================================

CREATE TABLE roles (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    codigo VARCHAR(30) NOT NULL UNIQUE,
    nombre VARCHAR(100) NOT NULL,
    descripcion VARCHAR(250),
    nivel_jerarquico INT NOT NULL DEFAULT 1 CHECK (nivel_jerarquico >= 1),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE permisos (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    codigo VARCHAR(60) NOT NULL UNIQUE, 
    modulo VARCHAR(50) NOT NULL,
    descripcion VARCHAR(250) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE rol_permisos (
    rol_id BIGINT NOT NULL,
    permiso_id BIGINT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (rol_id, permiso_id),
    CONSTRAINT fk_rol_permisos_rol FOREIGN KEY (rol_id) 
        REFERENCES roles(id) ON DELETE RESTRICT,
    CONSTRAINT fk_rol_permisos_permiso FOREIGN KEY (permiso_id) 
        REFERENCES permisos(id) ON DELETE RESTRICT
);

CREATE TABLE usuarios (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    sucursal_id BIGINT NOT NULL,
    rol_id BIGINT NOT NULL,
    nombre_completo VARCHAR(150) NOT NULL,
    usuario VARCHAR(50) NOT NULL UNIQUE,
    clave_hash VARCHAR(255) NOT NULL,
    email VARCHAR(100),
    telefono VARCHAR(30),
    activo BOOLEAN NOT NULL DEFAULT TRUE,
    ultimo_acceso TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_usuarios_sucursal FOREIGN KEY (sucursal_id) 
        REFERENCES sucursales(id) ON DELETE RESTRICT,
    CONSTRAINT fk_usuarios_rol FOREIGN KEY (rol_id) 
        REFERENCES roles(id) ON DELETE RESTRICT
);

CREATE INDEX idx_usuarios_sucursal ON usuarios(sucursal_id);
CREATE INDEX idx_usuarios_rol ON usuarios(rol_id);
CREATE INDEX idx_usuarios_activo ON usuarios(activo);

-- ==============================================================================
-- 4. MESAS Y SALÓN
-- ==============================================================================

CREATE TABLE mesas (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    sucursal_id BIGINT NOT NULL,
    numero_mesa VARCHAR(20) NOT NULL,
    sector_ambiente VARCHAR(50) NOT NULL DEFAULT 'SALON_PRINCIPAL',
    capacidad_personas INT NOT NULL DEFAULT 4 CHECK (capacidad_personas > 0),
    estado VARCHAR(30) NOT NULL DEFAULT 'LIBRE' CHECK (estado IN ('LIBRE', 'OCUPADA', 'RESERVADA', 'EN_LIMPIEZA')),
    activa BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_sucursal_mesa UNIQUE (sucursal_id, numero_mesa),
    CONSTRAINT fk_mesas_sucursal FOREIGN KEY (sucursal_id) 
        REFERENCES sucursales(id) ON DELETE RESTRICT
);

CREATE INDEX idx_mesas_sucursal ON mesas(sucursal_id);
CREATE INDEX idx_mesas_estado ON mesas(estado);

-- ==============================================================================
-- 5. GESTIÓN DE INSUMOS, UNIDADES DE MEDIDA Y PROVEEDORES
-- ==============================================================================

CREATE TABLE unidades_medida (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    codigo VARCHAR(20) NOT NULL UNIQUE,
    nombre VARCHAR(50) NOT NULL,
    simbolo VARCHAR(10) NOT NULL,
    permite_decimales BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE categorias_insumo (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nombre VARCHAR(100) NOT NULL UNIQUE,
    descripcion VARCHAR(250),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE proveedores (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    razon_social VARCHAR(150) NOT NULL,
    nit_ci VARCHAR(30) NOT NULL,
    contacto VARCHAR(100),
    telefono VARCHAR(30),
    direccion VARCHAR(250),
    email VARCHAR(100),
    activo BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE insumos (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    categoria_id BIGINT NOT NULL,
    unidad_medida_id BIGINT NOT NULL,
    codigo VARCHAR(30) NOT NULL UNIQUE,
    nombre VARCHAR(150) NOT NULL,
    descripcion VARCHAR(250),
    costo_unitario_promedio NUMERIC(12, 4) NOT NULL DEFAULT 0.0000 CHECK (costo_unitario_promedio >= 0),
    costo_ultima_compra NUMERIC(12, 4) NOT NULL DEFAULT 0.0000 CHECK (costo_ultima_compra >= 0),
    stock_minimo_alerta NUMERIC(12, 4) NOT NULL DEFAULT 0.0000 CHECK (stock_minimo_alerta >= 0),
    activo BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_insumos_categoria FOREIGN KEY (categoria_id) 
        REFERENCES categorias_insumo(id) ON DELETE RESTRICT,
    CONSTRAINT fk_insumos_unidad FOREIGN KEY (unidad_medida_id) 
        REFERENCES unidades_medida(id) ON DELETE RESTRICT
);

CREATE INDEX idx_insumos_categoria ON insumos(categoria_id);
CREATE INDEX idx_insumos_unidad ON insumos(unidad_medida_id);
CREATE INDEX idx_insumos_activo ON insumos(activo);

CREATE TABLE inventario_sucursal (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    sucursal_id BIGINT NOT NULL,
    insumo_id BIGINT NOT NULL,
    stock_actual NUMERIC(12, 4) NOT NULL DEFAULT 0.0000,
    ubicacion_almacen VARCHAR(100),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_sucursal_insumo UNIQUE (sucursal_id, insumo_id),
    CONSTRAINT fk_inv_sucursal FOREIGN KEY (sucursal_id) 
        REFERENCES sucursales(id) ON DELETE RESTRICT,
    CONSTRAINT fk_inv_insumo FOREIGN KEY (insumo_id) 
        REFERENCES insumos(id) ON DELETE RESTRICT
);

CREATE INDEX idx_inv_sucursal_insumo ON inventario_sucursal(sucursal_id, insumo_id);

CREATE TABLE movimientos_inventario (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    sucursal_id BIGINT NOT NULL,
    insumo_id BIGINT NOT NULL,
    usuario_id BIGINT NOT NULL,
    tipo_movimiento VARCHAR(35) NOT NULL CHECK (tipo_movimiento IN (
        'COMPRA_PROVEEDOR', 
        'CARGA_TANDA_SPIEDO', 
        'CONSUMO_VENTA_RECETA', 
        'MERMA_PRODUCCION', 
        'AJUSTE_INVENTARIO_POSITIVO', 
        'AJUSTE_INVENTARIO_NEGATIVO', 
        'TRANSFERENCIA_ENTRADA', 
        'TRANSFERENCIA_SALIDA'
    )),
    cantidad NUMERIC(12, 4) NOT NULL CHECK (cantidad > 0),
    stock_anterior NUMERIC(12, 4) NOT NULL,
    stock_posterior NUMERIC(12, 4) NOT NULL,
    costo_unitario_aplicado NUMERIC(12, 4) NOT NULL DEFAULT 0.0000 CHECK (costo_unitario_aplicado >= 0),
    motivo VARCHAR(250),
    documento_referencia VARCHAR(100),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_mov_sucursal FOREIGN KEY (sucursal_id) 
        REFERENCES sucursales(id) ON DELETE RESTRICT,
    CONSTRAINT fk_mov_insumo FOREIGN KEY (insumo_id) 
        REFERENCES insumos(id) ON DELETE RESTRICT,
    CONSTRAINT fk_mov_usuario FOREIGN KEY (usuario_id) 
        REFERENCES usuarios(id) ON DELETE RESTRICT
);

CREATE INDEX idx_mov_inv_sucursal ON movimientos_inventario(sucursal_id);
CREATE INDEX idx_mov_inv_insumo ON movimientos_inventario(insumo_id);
CREATE INDEX idx_mov_inv_tipo ON movimientos_inventario(tipo_movimiento);
CREATE INDEX idx_mov_inv_created_at ON movimientos_inventario(created_at);

-- ==============================================================================
-- 6. GESTIÓN OPERATIVA DE TANDAS DE SPIEDO (HORNEADAS POR ESPADAS)
-- ==============================================================================

CREATE TABLE tandas_spiedo (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    sucursal_id BIGINT NOT NULL,
    usuario_spiedero_id BIGINT NOT NULL,
    insumo_pollo_crudo_id BIGINT NOT NULL,
    numero_tanda VARCHAR(30) NOT NULL,
    horno_identificador VARCHAR(50) NOT NULL DEFAULT 'HORNO-SPIEDO-01',
    espadas_cargadas INT NOT NULL CHECK (espadas_cargadas > 0),
    pollos_por_espada INT NOT NULL DEFAULT 6 CHECK (pollos_por_espada > 0),
    total_pollos_crudos_cargados NUMERIC(12, 4) NOT NULL CHECK (total_pollos_crudos_cargados > 0),
    temperatura_inicial_horno_c NUMERIC(5, 2),
    hora_inicio_fuego TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    hora_estimada_salida TIMESTAMPTZ NOT NULL,
    hora_real_finalizado TIMESTAMPTZ,
    pollos_listos_para_venta NUMERIC(12, 4) NOT NULL DEFAULT 0.0000 CHECK (pollos_listos_para_venta >= 0),
    pollos_vendidos NUMERIC(12, 4) NOT NULL DEFAULT 0.0000 CHECK (pollos_vendidos >= 0),
    pollos_sobrantes_frios NUMERIC(12, 4) NOT NULL DEFAULT 0.0000 CHECK (pollos_sobrantes_frios >= 0),
    pollos_mermados_quemados NUMERIC(12, 4) NOT NULL DEFAULT 0.0000 CHECK (pollos_mermados_quemados >= 0),
    estado VARCHAR(30) NOT NULL DEFAULT 'EN_FUEGO' CHECK (estado IN (
        'EN_FUEGO', 
        'LISTO_DESPACHO', 
        'AGOTADO', 
        'CERRADO_CON_SOBRANTE'
    )),
    observaciones TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_sucursal_tanda UNIQUE (sucursal_id, numero_tanda),
    CONSTRAINT fk_tanda_sucursal FOREIGN KEY (sucursal_id) 
        REFERENCES sucursales(id) ON DELETE RESTRICT,
    CONSTRAINT fk_tanda_spiedero FOREIGN KEY (usuario_spiedero_id) 
        REFERENCES usuarios(id) ON DELETE RESTRICT,
    CONSTRAINT fk_tanda_insumo_pollo FOREIGN KEY (insumo_pollo_crudo_id) 
        REFERENCES insumos(id) ON DELETE RESTRICT
);

CREATE INDEX idx_tandas_sucursal ON tandas_spiedo(sucursal_id);
CREATE INDEX idx_tandas_estado ON tandas_spiedo(estado);
CREATE INDEX idx_tandas_inicio_fuego ON tandas_spiedo(hora_inicio_fuego);

-- ==============================================================================
-- 7. CATÁLOGO DE PRODUCTOS DE VENTA Y ESCANDALLO (BOM / RECETAS)
-- ==============================================================================

CREATE TABLE categorias_producto (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    codigo VARCHAR(30) NOT NULL UNIQUE,
    nombre VARCHAR(100) NOT NULL,
    descripcion VARCHAR(250),
    orden_menu INT NOT NULL DEFAULT 0,
    activo BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE productos (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    categoria_id BIGINT NOT NULL,
    codigo VARCHAR(30) NOT NULL UNIQUE,
    nombre VARCHAR(150) NOT NULL,
    descripcion VARCHAR(250),
    precio_venta NUMERIC(12, 2) NOT NULL CHECK (precio_venta >= 0),
    permite_descuento BOOLEAN NOT NULL DEFAULT TRUE,
    es_combo BOOLEAN NOT NULL DEFAULT FALSE,
    activo BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_productos_categoria FOREIGN KEY (categoria_id) 
        REFERENCES categorias_producto(id) ON DELETE RESTRICT
);

CREATE INDEX idx_productos_categoria ON productos(categoria_id);
CREATE INDEX idx_productos_codigo ON productos(codigo);
CREATE INDEX idx_productos_activo ON productos(activo);

CREATE TABLE recetas_escandallo (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    producto_id BIGINT NOT NULL,
    insumo_id BIGINT NOT NULL,
    cantidad_requerida NUMERIC(12, 4) NOT NULL CHECK (cantidad_requerida > 0),
    porcentaje_merma_esperada NUMERIC(5, 2) NOT NULL DEFAULT 0.00 CHECK (porcentaje_merma_esperada >= 0 AND porcentaje_merma_esperada <= 100),
    es_opcional BOOLEAN NOT NULL DEFAULT FALSE,
    notas VARCHAR(150),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_receta_producto_insumo UNIQUE (producto_id, insumo_id),
    CONSTRAINT fk_receta_producto FOREIGN KEY (producto_id) 
        REFERENCES productos(id) ON DELETE RESTRICT,
    CONSTRAINT fk_receta_insumo FOREIGN KEY (insumo_id) 
        REFERENCES insumos(id) ON DELETE RESTRICT
);

CREATE INDEX idx_recetas_producto ON recetas_escandallo(producto_id);
CREATE INDEX idx_recetas_insumo ON recetas_escandallo(insumo_id);

-- ==============================================================================
-- 8. MERMAS CRÍTICAS DE ASADO Y CONTROL DE PÉRDIDAS
-- ==============================================================================

CREATE TABLE tipos_merma (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    codigo VARCHAR(40) NOT NULL UNIQUE, 
    nombre VARCHAR(100) NOT NULL,
    descripcion VARCHAR(250),
    es_evitable BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE registro_mermas (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    sucursal_id BIGINT NOT NULL,
    usuario_id BIGINT NOT NULL,
    insumo_id BIGINT NOT NULL,
    producto_id BIGINT,
    tanda_spiedo_id BIGINT,
    orden_cancelada_id BIGINT,
    tipo_merma_id BIGINT NOT NULL,
    cantidad NUMERIC(12, 4) NOT NULL CHECK (cantidad > 0),
    costo_unitario NUMERIC(12, 4) NOT NULL DEFAULT 0.0000 CHECK (costo_unitario >= 0),
    costo_total_perdida NUMERIC(12, 2) NOT NULL CHECK (costo_total_perdida >= 0),
    observacion_motivo TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_mermas_sucursal FOREIGN KEY (sucursal_id) 
        REFERENCES sucursales(id) ON DELETE RESTRICT,
    CONSTRAINT fk_mermas_usuario FOREIGN KEY (usuario_id) 
        REFERENCES usuarios(id) ON DELETE RESTRICT,
    CONSTRAINT fk_mermas_insumo FOREIGN KEY (insumo_id) 
        REFERENCES insumos(id) ON DELETE RESTRICT,
    CONSTRAINT fk_mermas_producto FOREIGN KEY (producto_id) 
        REFERENCES productos(id) ON DELETE RESTRICT,
    CONSTRAINT fk_mermas_tanda FOREIGN KEY (tanda_spiedo_id) 
        REFERENCES tandas_spiedo(id) ON DELETE RESTRICT,
    CONSTRAINT fk_mermas_tipo FOREIGN KEY (tipo_merma_id) 
        REFERENCES tipos_merma(id) ON DELETE RESTRICT
);

CREATE INDEX idx_mermas_sucursal ON registro_mermas(sucursal_id);
CREATE INDEX idx_mermas_insumo ON registro_mermas(insumo_id);
CREATE INDEX idx_mermas_tipo ON registro_mermas(tipo_merma_id);
CREATE INDEX idx_mermas_tanda ON registro_mermas(tanda_spiedo_id);
CREATE INDEX idx_mermas_created_at ON registro_mermas(created_at);

-- ==============================================================================
-- 9. CONTROL DE CAJA, TURNOS Y ARQUEO CIEGO DESGLOSADO
-- ==============================================================================

CREATE TABLE cajas (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    sucursal_id BIGINT NOT NULL,
    codigo VARCHAR(20) NOT NULL,
    nombre VARCHAR(100) NOT NULL,
    activa BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_sucursal_caja UNIQUE (sucursal_id, codigo),
    CONSTRAINT fk_cajas_sucursal FOREIGN KEY (sucursal_id) 
        REFERENCES sucursales(id) ON DELETE RESTRICT
);

CREATE TABLE turnos_caja (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    caja_id BIGINT NOT NULL,
    usuario_id BIGINT NOT NULL,
    fecha_apertura TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    monto_apertura NUMERIC(12, 2) NOT NULL CHECK (monto_apertura >= 0),
    fecha_cierre TIMESTAMPTZ,
    
    ventas_efectivo_sistema NUMERIC(12, 2) NOT NULL DEFAULT 0.00 CHECK (ventas_efectivo_sistema >= 0),
    ventas_qr_sistema NUMERIC(12, 2) NOT NULL DEFAULT 0.00 CHECK (ventas_qr_sistema >= 0),
    ventas_tarjeta_sistema NUMERIC(12, 2) NOT NULL DEFAULT 0.00 CHECK (ventas_tarjeta_sistema >= 0),
    ventas_otros_digitales_sistema NUMERIC(12, 2) NOT NULL DEFAULT 0.00 CHECK (ventas_otros_digitales_sistema >= 0),
    ingresos_extra_sistema NUMERIC(12, 2) NOT NULL DEFAULT 0.00 CHECK (ingresos_extra_sistema >= 0),
    egresos_extra_sistema NUMERIC(12, 2) NOT NULL DEFAULT 0.00 CHECK (egresos_extra_sistema >= 0),
    saldo_teorico_efectivo NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    
    monto_cierre_efectivo_declarado NUMERIC(12, 2) CHECK (monto_cierre_efectivo_declarado >= 0),
    monto_cierre_qr_declarado NUMERIC(12, 2) CHECK (monto_cierre_qr_declarado >= 0),
    monto_cierre_tarjetas_declarado NUMERIC(12, 2) CHECK (monto_cierre_tarjetas_declarado >= 0),
    
    diferencia_efectivo NUMERIC(12, 2) DEFAULT 0.00,
    diferencia_qr NUMERIC(12, 2) DEFAULT 0.00,
    diferencia_tarjeta NUMERIC(12, 2) DEFAULT 0.00,
    diferencia_total NUMERIC(12, 2) DEFAULT 0.00,
    
    estado VARCHAR(20) NOT NULL DEFAULT 'ABIERTO' CHECK (estado IN ('ABIERTO', 'CERRADO', 'AUDITADO')),
    observaciones_cierre TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_turnos_caja FOREIGN KEY (caja_id) 
        REFERENCES cajas(id) ON DELETE RESTRICT,
    CONSTRAINT fk_turnos_usuario FOREIGN KEY (usuario_id) 
        REFERENCES usuarios(id) ON DELETE RESTRICT,
    CONSTRAINT ck_turnos_fechas CHECK (fecha_cierre IS NULL OR fecha_cierre >= fecha_apertura)
);

CREATE UNIQUE INDEX uq_caja_turno_abierto_activo 
ON turnos_caja(caja_id) 
WHERE estado = 'ABIERTO';

CREATE UNIQUE INDEX uq_usuario_turno_abierto_activo
ON turnos_caja(usuario_id)
WHERE estado = 'ABIERTO';

CREATE INDEX idx_turnos_caja ON turnos_caja(caja_id);
CREATE INDEX idx_turnos_usuario ON turnos_caja(usuario_id);
CREATE INDEX idx_turnos_estado ON turnos_caja(estado);
CREATE INDEX idx_turnos_fecha_apertura ON turnos_caja(fecha_apertura);

CREATE TABLE movimientos_caja (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    turno_caja_id BIGINT NOT NULL,
    usuario_id BIGINT NOT NULL,
    tipo VARCHAR(25) NOT NULL CHECK (tipo IN ('INGRESO_EXTRA', 'EGRESO_GASTO_MENOR', 'EGRESO_ADELANTO', 'RETIRO_PROPIETARIO')),
    monto NUMERIC(12, 2) NOT NULL CHECK (monto > 0),
    concepto VARCHAR(250) NOT NULL,
    beneficiario VARCHAR(150),
    comprobante_adjunto VARCHAR(100),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_mov_caja_turno FOREIGN KEY (turno_caja_id) 
        REFERENCES turnos_caja(id) ON DELETE RESTRICT,
    CONSTRAINT fk_mov_caja_usuario FOREIGN KEY (usuario_id) 
        REFERENCES usuarios(id) ON DELETE RESTRICT
);

CREATE INDEX idx_mov_caja_turno ON movimientos_caja(turno_caja_id);
CREATE INDEX idx_mov_caja_tipo ON movimientos_caja(tipo);

-- ==============================================================================
-- 10. CANALES DE VENTA, FORMAS DE PAGO Y CLIENTES
-- ==============================================================================

CREATE TABLE canales_venta (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    codigo VARCHAR(30) NOT NULL UNIQUE,
    nombre VARCHAR(100) NOT NULL,
    porcentaje_comision NUMERIC(5, 2) NOT NULL DEFAULT 0.00 CHECK (porcentaje_comision >= 0 AND porcentaje_comision <= 100),
    requiere_datos_repartidor BOOLEAN NOT NULL DEFAULT FALSE,
    activo BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE formas_pago (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    codigo VARCHAR(30) NOT NULL UNIQUE,
    nombre VARCHAR(100) NOT NULL,
    tipo_agrupacion VARCHAR(20) NOT NULL CHECK (tipo_agrupacion IN ('EFECTIVO', 'QR', 'TARJETA', 'OTRO')),
    es_digital BOOLEAN NOT NULL DEFAULT FALSE,
    activo BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE clientes (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    nit_ci VARCHAR(30) NOT NULL UNIQUE,
    razon_social VARCHAR(150) NOT NULL,
    telefono VARCHAR(30),
    direccion VARCHAR(250),
    email VARCHAR(100),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_clientes_nit ON clientes(nit_ci);

-- ==============================================================================
-- 11. GESTIÓN DE COMANDAS, ÓRDENES, CANCELACIONES Y PAGOS
-- ==============================================================================

CREATE TABLE ordenes (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    sucursal_id BIGINT NOT NULL,
    turno_caja_id BIGINT NOT NULL,
    canal_venta_id BIGINT NOT NULL,
    cliente_id BIGINT NOT NULL,
    usuario_cajero_id BIGINT NOT NULL,
    mesa_id BIGINT,
    numero_comanda VARCHAR(30) NOT NULL,
    codigo_pedido_externo VARCHAR(80),
    
    estado_comanda VARCHAR(30) NOT NULL DEFAULT 'PENDIENTE' CHECK (estado_comanda IN (
        'PENDIENTE', 
        'EN_PREPARACION', 
        'LISTO_PARA_ENTREGA', 
        'ENTREGADO', 
        'CANCELADO'
    )),
    
    motivo_cancelacion TEXT,
    usuario_cancelo_id BIGINT,
    comida_fue_preparada BOOLEAN NOT NULL DEFAULT FALSE,
    requirio_merma_desperdicio BOOLEAN NOT NULL DEFAULT FALSE,
    fecha_cancelacion TIMESTAMPTZ,
    
    subtotal NUMERIC(12, 2) NOT NULL DEFAULT 0.00 CHECK (subtotal >= 0),
    descuento NUMERIC(12, 2) NOT NULL DEFAULT 0.00 CHECK (descuento >= 0),
    total_comision_canal NUMERIC(12, 2) NOT NULL DEFAULT 0.00 CHECK (total_comision_canal >= 0),
    total_neto NUMERIC(12, 2) NOT NULL DEFAULT 0.00 CHECK (total_neto >= 0),
    
    notas_cliente_comanda TEXT,
    pagada BOOLEAN NOT NULL DEFAULT FALSE,
    fecha_pago TIMESTAMPTZ,
    
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    fecha_despachado TIMESTAMPTZ,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    
    CONSTRAINT uq_sucursal_comanda UNIQUE (sucursal_id, numero_comanda),
    CONSTRAINT fk_orden_sucursal FOREIGN KEY (sucursal_id) 
        REFERENCES sucursales(id) ON DELETE RESTRICT,
    CONSTRAINT fk_orden_turno FOREIGN KEY (turno_caja_id) 
        REFERENCES turnos_caja(id) ON DELETE RESTRICT,
    CONSTRAINT fk_orden_canal FOREIGN KEY (canal_venta_id) 
        REFERENCES canales_venta(id) ON DELETE RESTRICT,
    CONSTRAINT fk_orden_cliente FOREIGN KEY (cliente_id) 
        REFERENCES clientes(id) ON DELETE RESTRICT,
    CONSTRAINT fk_orden_cajero FOREIGN KEY (usuario_cajero_id) 
        REFERENCES usuarios(id) ON DELETE RESTRICT,
    CONSTRAINT fk_orden_mesa FOREIGN KEY (mesa_id) 
        REFERENCES mesas(id) ON DELETE RESTRICT,
    CONSTRAINT fk_orden_cancelo FOREIGN KEY (usuario_cancelo_id) 
        REFERENCES usuarios(id) ON DELETE RESTRICT
);

ALTER TABLE registro_mermas 
ADD CONSTRAINT fk_mermas_orden_cancelada 
FOREIGN KEY (orden_cancelada_id) REFERENCES ordenes(id) ON DELETE RESTRICT;

CREATE INDEX idx_ordenes_sucursal ON ordenes(sucursal_id);
CREATE INDEX idx_ordenes_turno ON ordenes(turno_caja_id);
CREATE INDEX idx_ordenes_canal ON ordenes(canal_venta_id);
CREATE INDEX idx_ordenes_mesa ON ordenes(mesa_id);
CREATE INDEX idx_ordenes_estado ON ordenes(estado_comanda);
CREATE INDEX idx_ordenes_created_at ON ordenes(created_at);
CREATE INDEX idx_ordenes_comanda ON ordenes(numero_comanda);
CREATE INDEX idx_ordenes_externo ON ordenes(codigo_pedido_externo);

CREATE TABLE orden_detalles (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    orden_id BIGINT NOT NULL,
    producto_id BIGINT NOT NULL,
    cantidad NUMERIC(12, 4) NOT NULL CHECK (cantidad > 0),
    precio_unitario NUMERIC(12, 2) NOT NULL CHECK (precio_unitario >= 0),
    subtotal NUMERIC(12, 2) NOT NULL CHECK (subtotal >= 0),
    descuento NUMERIC(12, 2) NOT NULL DEFAULT 0.00 CHECK (descuento >= 0),
    total_linea NUMERIC(12, 2) NOT NULL CHECK (total_linea >= 0),
    notas_especiales VARCHAR(250),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_det_orden FOREIGN KEY (orden_id) 
        REFERENCES ordenes(id) ON DELETE RESTRICT,
    CONSTRAINT fk_det_producto FOREIGN KEY (producto_id) 
        REFERENCES productos(id) ON DELETE RESTRICT
);

CREATE INDEX idx_orden_detalles_orden ON orden_detalles(orden_id);
CREATE INDEX idx_orden_detalles_producto ON orden_detalles(producto_id);

CREATE TABLE orden_pagos (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    orden_id BIGINT NOT NULL,
    turno_caja_id BIGINT NOT NULL,
    forma_pago_id BIGINT NOT NULL,
    monto_pagado NUMERIC(12, 2) NOT NULL CHECK (monto_pagado > 0),
    monto_recibido NUMERIC(12, 2) CHECK (monto_recibido >= monto_pagado),
    cambio_devuelto NUMERIC(12, 2) DEFAULT 0.00 CHECK (cambio_devuelto >= 0),
    referencia_transaccion VARCHAR(100),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_pagos_orden FOREIGN KEY (orden_id) 
        REFERENCES ordenes(id) ON DELETE RESTRICT,
    CONSTRAINT fk_pagos_turno FOREIGN KEY (turno_caja_id) 
        REFERENCES turnos_caja(id) ON DELETE RESTRICT,
    CONSTRAINT fk_pagos_forma FOREIGN KEY (forma_pago_id) 
        REFERENCES formas_pago(id) ON DELETE RESTRICT
);

CREATE INDEX idx_orden_pagos_orden ON orden_pagos(orden_id);
CREATE INDEX idx_orden_pagos_turno ON orden_pagos(turno_caja_id);
CREATE INDEX idx_orden_pagos_forma ON orden_pagos(forma_pago_id);

-- ==============================================================================
-- 12. DATASET DE ENTRENAMIENTO PARA MACHINE LEARNING (FORECAST DEMANDA HORARIA)
-- ==============================================================================

CREATE TABLE dataset_demanda_horaria (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    sucursal_id BIGINT NOT NULL,
    fecha DATE NOT NULL,
    
    anio INT GENERATED ALWAYS AS (EXTRACT(YEAR FROM fecha)::INT) STORED,
    mes INT GENERATED ALWAYS AS (EXTRACT(MONTH FROM fecha)::INT) STORED,
    dia INT GENERATED ALWAYS AS (EXTRACT(DAY FROM fecha)::INT) STORED,
    dia_semana INT GENERATED ALWAYS AS (EXTRACT(ISODOW FROM fecha)::INT) STORED,
    
    hora INT NOT NULL CHECK (hora BETWEEN 0 AND 23),
    franja_servicio VARCHAR(30) NOT NULL,
    canal_venta_id BIGINT NOT NULL,
    
    cantidad_pollos_enteros_equivalente NUMERIC(12, 4) NOT NULL DEFAULT 0.0000,
    total_ordenes_atendidas INT NOT NULL DEFAULT 0,
    total_ingresos_brutos NUMERIC(12, 2) NOT NULL DEFAULT 0.00,
    
    es_feriado BOOLEAN NOT NULL DEFAULT FALSE,
    es_quincena_fin_mes BOOLEAN NOT NULL DEFAULT FALSE,
    temperatura_promedio_celsius NUMERIC(5, 2),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uq_dataset_forecast UNIQUE (sucursal_id, fecha, hora, canal_venta_id),
    CONSTRAINT fk_ds_sucursal FOREIGN KEY (sucursal_id) 
        REFERENCES sucursales(id) ON DELETE RESTRICT,
    CONSTRAINT fk_ds_canal FOREIGN KEY (canal_venta_id) 
        REFERENCES canales_venta(id) ON DELETE RESTRICT
);

CREATE INDEX idx_dataset_fecha_hora ON dataset_demanda_horaria(fecha, hora);
CREATE INDEX idx_dataset_sucursal ON dataset_demanda_horaria(sucursal_id);
CREATE INDEX idx_dataset_dia_semana ON dataset_demanda_horaria(dia_semana);

CREATE TABLE registro_eventos_auditoria (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    sucursal_id BIGINT,
    usuario_id BIGINT,
    tabla_afectada VARCHAR(60) NOT NULL,
    registro_id BIGINT NOT NULL,
    accion VARCHAR(20) NOT NULL CHECK (accion IN ('INSERT', 'UPDATE', 'DELETE', 'LOGIN', 'ARQUEO_CIERRE', 'CANCELACION')),
    datos_anteriores JSONB,
    datos_nuevos JSONB,
    direccion_ip VARCHAR(45),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX idx_audit_tabla_reg ON registro_eventos_auditoria(tabla_afectada, registro_id);
CREATE INDEX idx_audit_created_at ON registro_eventos_auditoria(created_at);

-- ==============================================================================
-- 13. VISTAS
-- ==============================================================================

CREATE OR REPLACE VIEW v_comandas_cocina_operativa AS
SELECT 
    o.id AS orden_id,
    s.nombre AS sucursal,
    o.numero_comanda,
    cv.nombre AS canal_venta,
    COALESCE(m.numero_mesa, 'N/A') AS mesa,
    o.estado_comanda,
    o.notas_cliente_comanda,
    o.created_at AS hora_ingreso,
    od.id AS detalle_id,
    p.nombre AS producto,
    od.cantidad,
    od.notas_especiales
FROM ordenes o
JOIN sucursales s ON o.sucursal_id = s.id
JOIN canales_venta cv ON o.canal_venta_id = cv.id
LEFT JOIN mesas m ON o.mesa_id = m.id
JOIN orden_detalles od ON o.id = od.orden_id
JOIN productos p ON od.producto_id = p.id
WHERE o.estado_comanda IN ('PENDIENTE', 'EN_PREPARACION', 'LISTO_PARA_ENTREGA')
ORDER BY o.created_at ASC;

CREATE OR REPLACE VIEW v_control_tandas_spiedo AS
SELECT 
    t.id AS tanda_id,
    s.nombre AS sucursal,
    t.numero_tanda,
    t.horno_identificador,
    u.nombre_completo AS maestro_spiedero,
    t.espadas_cargadas,
    t.total_pollos_crudos_cargados,
    t.hora_inicio_fuego,
    t.hora_estimada_salida,
    t.hora_real_finalizado,
    t.pollos_listos_para_venta,
    t.pollos_vendidos,
    (t.pollos_listos_para_venta - t.pollos_vendidos - t.pollos_sobrantes_frios - t.pollos_mermados_quemados) AS pollos_disponibles_actuales,
    t.pollos_sobrantes_frios,
    t.pollos_mermados_quemados,
    t.estado
FROM tandas_spiedo t
JOIN sucursales s ON t.sucursal_id = s.id
JOIN usuarios u ON t.usuario_spiedero_id = u.id
ORDER BY t.hora_inicio_fuego DESC;

CREATE OR REPLACE VIEW v_rentabilidad_por_producto_admin AS
SELECT 
    p.id AS producto_id,
    p.codigo,
    p.nombre AS producto,
    cp.nombre AS categoria,
    p.precio_venta,
    COALESCE(SUM(re.cantidad_requerida * i.costo_unitario_promedio * (1 + re.porcentaje_merma_esperada / 100)), 0)::NUMERIC(12, 2) AS costo_insumos_escandallo,
    (p.precio_venta - COALESCE(SUM(re.cantidad_requerida * i.costo_unitario_promedio * (1 + re.porcentaje_merma_esperada / 100)), 0))::NUMERIC(12, 2) AS margen_bruto_unitario,
    CASE 
        WHEN p.precio_venta > 0 THEN 
            ROUND(((p.precio_venta - COALESCE(SUM(re.cantidad_requerida * i.costo_unitario_promedio * (1 + re.porcentaje_merma_esperada / 100)), 0)) / p.precio_venta * 100), 2)
        ELSE 0 
    END AS porcentaje_margen_bruto
FROM productos p
JOIN categorias_producto cp ON p.categoria_id = cp.id
LEFT JOIN recetas_escandallo re ON p.id = re.producto_id
LEFT JOIN insumos i ON re.insumo_id = i.id
WHERE p.activo = TRUE
GROUP BY p.id, p.codigo, p.nombre, cp.nombre, p.precio_venta
ORDER BY margen_bruto_unitario DESC;

CREATE OR REPLACE VIEW v_auditoria_arqueos_ciegos AS
SELECT 
    tc.id AS turno_id,
    s.nombre AS sucursal,
    c.nombre AS caja,
    u.nombre_completo AS cajero,
    tc.fecha_apertura,
    tc.fecha_cierre,
    tc.monto_apertura,
    tc.ventas_efectivo_sistema,
    tc.ventas_qr_sistema,
    tc.ventas_tarjeta_sistema,
    tc.saldo_teorico_efectivo,
    tc.monto_cierre_efectivo_declarado,
    tc.monto_cierre_qr_declarado,
    tc.monto_cierre_tarjetas_declarado,
    tc.diferencia_efectivo,
    tc.diferencia_qr,
    tc.diferencia_tarjeta,
    tc.diferencia_total,
    CASE 
        WHEN tc.diferencia_total = 0 THEN 'CUADRE_PERFECTO'
        WHEN tc.diferencia_total > 0 THEN 'SOBRANTE'
        ELSE 'FALTANTE'
    END AS diagnostico_global,
    tc.estado,
    tc.observaciones_cierre
FROM turnos_caja tc
JOIN cajas c ON tc.caja_id = c.id
JOIN sucursales s ON c.sucursal_id = s.id
JOIN usuarios u ON tc.usuario_id = u.id
ORDER BY tc.fecha_apertura DESC;

-- ==============================================================================
-- 14. TRIGGERS
-- ==============================================================================

CREATE OR REPLACE FUNCTION fn_calcular_cierre_turno_ciego()
RETURNS TRIGGER AS $$
BEGIN
    IF NEW.estado = 'CERRADO' AND OLD.estado = 'ABIERTO' THEN
        NEW.saldo_teorico_efectivo := COALESCE(NEW.monto_apertura, 0) 
                                      + COALESCE(NEW.ventas_efectivo_sistema, 0) 
                                      + COALESCE(NEW.ingresos_extra_sistema, 0) 
                                      - COALESCE(NEW.egresos_extra_sistema, 0);
        
        IF NEW.monto_cierre_efectivo_declarado IS NOT NULL THEN
            NEW.diferencia_efectivo := NEW.monto_cierre_efectivo_declarado - NEW.saldo_teorico_efectivo;
        ELSE
            NEW.diferencia_efectivo := 0.00;
        END IF;
        
        IF NEW.monto_cierre_qr_declarado IS NOT NULL THEN
            NEW.diferencia_qr := NEW.monto_cierre_qr_declarado - COALESCE(NEW.ventas_qr_sistema, 0);
        ELSE
            NEW.diferencia_qr := 0.00;
        END IF;

        IF NEW.monto_cierre_tarjetas_declarado IS NOT NULL THEN
            NEW.diferencia_tarjeta := NEW.monto_cierre_tarjetas_declarado - COALESCE(NEW.ventas_tarjeta_sistema, 0);
        ELSE
            NEW.diferencia_tarjeta := 0.00;
        END IF;
        
        NEW.diferencia_total := NEW.diferencia_efectivo + NEW.diferencia_qr + NEW.diferencia_tarjeta;
        NEW.fecha_cierre := COALESCE(NEW.fecha_cierre, CURRENT_TIMESTAMP);
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_cierre_turno_ciego
BEFORE UPDATE ON turnos_caja
FOR EACH ROW
EXECUTE FUNCTION fn_calcular_cierre_turno_ciego();
