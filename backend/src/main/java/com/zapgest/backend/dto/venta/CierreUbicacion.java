package com.zapgest.backend.dto.venta;

import java.math.BigDecimal;

// Una fila del cierre de caja: lo que salio de UNA ubicacion en el dia.
// Tipos envueltos (Long) porque la consulta JPQL construye este registro directamente.
public record CierreUbicacion(Long ubicacionId, String ubicacion, Long ventas, Long pares, BigDecimal total) {
}
