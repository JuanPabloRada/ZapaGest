package com.zapgest.backend.dto.traslado;

import tools.jackson.databind.annotation.JsonDeserialize;

import com.zapgest.backend.config.CantidadFlexibleDeserializer;

// PATCH /api/traslados/{id}/recibir-con-diferencia
// { cantidadRecibida, motivo, y si llego otra cosa: referenciaId, colorId, tallaId, calidadId (los que cambien) }
public record RecepcionDiferenciaRequest(
        @JsonDeserialize(using = CantidadFlexibleDeserializer.class) Integer cantidadRecibida,
        Long referenciaId, Long colorId, Long tallaId, Long calidadId, String motivo) {
}
