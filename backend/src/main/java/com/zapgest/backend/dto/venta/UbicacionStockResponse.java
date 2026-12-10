package com.zapgest.backend.dto.venta;

// Cuantos pares de una variante hay en una ubicacion (para elegir de donde sale cada linea)
public record UbicacionStockResponse(Long ubicacionId, String ubicacion, int cantidad) {
}
