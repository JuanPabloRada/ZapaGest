package com.zapgest.backend.dto.venta;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

// Respuesta de POST /api/ventas (201) y de cada venta en GET /api/ventas.
public record VentaResponse(Long id, Instant fecha, BigDecimal total, int pares, List<LineaVentaResponse> lineas,
        String metodoPago) {
}
