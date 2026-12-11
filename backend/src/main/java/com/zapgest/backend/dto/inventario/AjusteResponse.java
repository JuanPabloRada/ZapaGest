package com.zapgest.backend.dto.inventario;

import java.time.Instant;

// Una correccion de inventario tal como quedo registrada (trazabilidad: que, de cuanto a cuanto, quien, cuando, por que)
public record AjusteResponse(
        Long id,
        Long varianteId,
        String marca,
        String modelo,
        String referencia,
        String color,
        String talla,
        String calidad,
        Long ubicacionId,
        String ubicacion,
        int cantidadAnterior,
        int cantidadNueva,
        int diferencia,
        String motivo,
        String usuario,
        Instant fecha,
        String tipo,            // CANTIDAD o RECLASIFICACION
        String destino) {       // RECLASIFICACION: producto al que pasaron los pares
}
