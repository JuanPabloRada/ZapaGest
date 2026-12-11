package com.zapgest.backend.dto.inventario;

import tools.jackson.databind.annotation.JsonDeserialize;

import com.zapgest.backend.config.CantidadFlexibleDeserializer;

// POST /api/inventario/ajustes/reclasificar: N pares de una variante en una ubicacion estaban mal registrados
// (otra referencia, color, talla o calidad). Pasan a la variante correcta en la misma ubicacion.
// { varianteId, ubicacionId, cantidad, referenciaId, colorId, tallaId, calidadId, motivo }
public record ReclasificacionRequest(Long varianteId, Long ubicacionId,
        @JsonDeserialize(using = CantidadFlexibleDeserializer.class) Integer cantidad,
        Long referenciaId, Long colorId, Long tallaId, Long calidadId, String motivo) {
}
