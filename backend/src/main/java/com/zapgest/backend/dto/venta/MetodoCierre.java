package com.zapgest.backend.dto.venta;

import java.math.BigDecimal;

import com.zapgest.backend.models.MetodoPago;

// Cierre de caja por metodo de pago. Con ubicacionId, total = subtotal de las lineas de esa ubicacion.
public record MetodoCierre(MetodoPago metodoPago, Long cantidadVentas, BigDecimal total) {
}
