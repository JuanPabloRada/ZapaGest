package com.zapgest.backend.dto.catalogo;

import java.math.BigDecimal;

// Incluye el costo: solo se entrega al Dueño (ver SeguridadConfig, /api/variantes)
public record PreciosVarianteResponse(Long varianteId, String color, String talla, String calidad,
        BigDecimal costo, BigDecimal precioMinimo, BigDecimal precioSugerido) {
}
