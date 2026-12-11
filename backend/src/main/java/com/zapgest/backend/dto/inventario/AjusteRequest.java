package com.zapgest.backend.dto.inventario;

import tools.jackson.databind.annotation.JsonDeserialize;

import com.zapgest.backend.config.CantidadFlexibleDeserializer;

// POST /api/inventario/ajustes: deja el stock de una variante en una ubicacion en "cantidadNueva".
// { varianteId, ubicacionId, cantidadNueva (0 a 100.000), motivo (obligatorio) }
public record AjusteRequest(Long varianteId, Long ubicacionId,
        @JsonDeserialize(using = CantidadFlexibleDeserializer.class) Integer cantidadNueva, String motivo) {
}
