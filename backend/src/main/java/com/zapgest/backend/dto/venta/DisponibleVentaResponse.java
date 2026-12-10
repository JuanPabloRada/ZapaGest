package com.zapgest.backend.dto.venta;

import java.math.BigDecimal;
import java.util.List;

// GET /api/ventas/disponibles: una variante con stock, lista para vender.
// Trae el precio minimo (el vendedor necesita saber hasta donde puede bajar) pero NUNCA el costo.
public record DisponibleVentaResponse(
        Long varianteId,
        String referencia,
        String marca,
        String modelo,
        String color,
        String talla,
        String calidad,
        BigDecimal precioSugerido,
        BigDecimal precioMinimo,
        int total,
        List<UbicacionStockResponse> ubicaciones) {
}
