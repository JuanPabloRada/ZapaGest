package com.zapgest.backend.dto.venta;

import java.util.List;

// POST /api/ventas: { "lineas": [ { varianteId, ubicacionId, cantidad, precioUnitario? }, ... ] }
// metodoPago: EFECTIVO, TRANSFERENCIA o TARJETA (obligatorio). Llega como texto para responder 400 en espanol.
public record VentaRequest(List<LineaVentaRequest> lineas, String metodoPago) {

    public VentaRequest(List<LineaVentaRequest> lineas) {
        this(lineas, null);
    }
}
