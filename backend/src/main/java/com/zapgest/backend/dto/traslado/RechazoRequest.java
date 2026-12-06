package com.zapgest.backend.dto.traslado;

// PATCH /api/traslados/{id}/rechazar: { motivo } (obligatorio, maximo 255 caracteres)
public record RechazoRequest(String motivo) {
}
