package com.zapgest.backend.dto.traslado;

import tools.jackson.databind.annotation.JsonDeserialize;

import com.zapgest.backend.config.CantidadFlexibleDeserializer;

// POST /api/traslados: { origenId, destinoId, varianteId, cantidad }
public record TrasladoRequest(Long origenId, Long destinoId, Long varianteId, @JsonDeserialize(using = CantidadFlexibleDeserializer.class) Integer cantidad) {
}
