package com.zapgest.backend.dto.venta;

import java.util.List;

// POST /api/ventas: { "lineas": [ { varianteId, ubicacionId, cantidad, precioUnitario? }, ... ] }
public record VentaRequest(List<LineaVentaRequest> lineas) {
}
