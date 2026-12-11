package com.zapgest.backend.dto.venta;

import tools.jackson.databind.annotation.JsonDeserialize;

import com.zapgest.backend.config.CantidadFlexibleDeserializer;

import java.math.BigDecimal;

// Una linea de POST /api/ventas. precioUnitario es opcional: si no llega, se usa el precio sugerido.
public record LineaVentaRequest(Long varianteId, Long ubicacionId, @JsonDeserialize(using = CantidadFlexibleDeserializer.class) Integer cantidad, BigDecimal precioUnitario) {
}
