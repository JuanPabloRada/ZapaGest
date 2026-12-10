package com.zapgest.backend.dto.venta;

import tools.jackson.databind.annotation.JsonDeserialize;

import com.zapgest.backend.config.CantidadFlexibleDeserializer;
import com.zapgest.backend.models.TipoPosventa;

// POST /api/ventas/{id}/posventa { lineaId, tipo: DEVOLUCION|GARANTIA, cantidad, ubicacionId (opcional), motivo }
public record PosventaRequest(Long lineaId, TipoPosventa tipo,
        @JsonDeserialize(using = CantidadFlexibleDeserializer.class) Integer cantidad, Long ubicacionId, String motivo) {
}
