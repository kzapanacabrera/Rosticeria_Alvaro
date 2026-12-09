package com.spiedopos.inventory.domain.model;

public enum MovementType {
    PURCHASE,           // Ingreso por compra a proveedor
    SALE_CONSUMPTION,   // Consumo por venta en POS / Receta
    WASTE_MERMA,        // Merma / Desecho (pollo quemado, merma de pelado de papa, aceite usado)
    ADJUSTMENT          // Ajuste de inventario físico
}
