package com.zapgest.backend.dto;

// PATCH /api/usuarios/{id}: {"activo": true|false} para activar o desactivar,
// o {"ubicacionId": 3} para cambiar la ubicacion (Sprint 3). Se puede mandar uno u otro.
public record CambiarEstadoUsuarioRequest(Boolean activo, Long ubicacionId) {

    public CambiarEstadoUsuarioRequest(Boolean activo) {
        this(activo, null);
    }
}
