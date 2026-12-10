package com.zapgest.backend.dto.inventario;

import tools.jackson.databind.annotation.JsonDeserialize;

import com.zapgest.backend.config.CantidadFlexibleDeserializer;

// POST /api/inventario/ingresos (HU-07): lo que llega a una ubicacion.
// Todo por id, igual que el resto de la API.
public record IngresoRequest(
        Long ubicacionId,
        Long referenciaId,
        Long colorId,
        Long tallaId,
        Long calidadId,
        @JsonDeserialize(using = CantidadFlexibleDeserializer.class) Integer cantidad) {
}
