package com.zapgest.backend.dto.venta;

import java.math.BigDecimal;
import java.time.Instant;

public record PosventaResponse(Long id, String tipo, Long ventaId, Long lineaId, String producto, Long ubicacionId,
        String ubicacion, int cantidad, BigDecimal montoDevuelto, String motivo, String usuario, Instant fecha) {
}
