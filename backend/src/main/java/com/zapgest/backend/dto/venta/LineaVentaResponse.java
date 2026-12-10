package com.zapgest.backend.dto.venta;

import java.math.BigDecimal;

// Una linea de la venta tal como quedo guardada. A proposito sin costo de adquisicion.
public record LineaVentaResponse(
        Long varianteId,
        String marca,
        String modelo,          // nombre de la referencia
        String referencia,      // codigo
        String color,
        String talla,
        String calidad,
        Long ubicacionId,
        String ubicacion,
        int cantidad,
        BigDecimal precioUnitario,
        BigDecimal subtotal,
        Long lineaId) {        // para devoluciones y garantias
}
