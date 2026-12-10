package com.zapgest.backend.models;

// DEVOLUCION: el cliente devuelve pares; vuelven al stock y se le devuelve el dinero.
// GARANTIA: el par salio defectuoso; se le entrega uno igual (sale del stock) y el defectuoso NO vuelve a venta.
public enum TipoPosventa {
    DEVOLUCION,
    GARANTIA
}
