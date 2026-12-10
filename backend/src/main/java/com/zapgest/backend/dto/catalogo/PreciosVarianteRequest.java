package com.zapgest.backend.dto.catalogo;

import java.math.BigDecimal;

public record PreciosVarianteRequest(BigDecimal costo, BigDecimal precioMinimo, BigDecimal precioSugerido) {
}
