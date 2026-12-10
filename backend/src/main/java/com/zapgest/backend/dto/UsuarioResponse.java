package com.zapgest.backend.dto;

import com.zapgest.backend.models.Rol;
import com.zapgest.backend.models.Usuario;

// Lo que la API devuelve de un usuario. NO incluye la contraseña.
// ubicacionId y ubicacion (nombre) son null para el Dueño.
public record UsuarioResponse(Long id, String nombre, String username, Rol rol, Boolean activo,
        Long ubicacionId, String ubicacion) {

    public UsuarioResponse(Long id, String nombre, String username, Rol rol, Boolean activo) {
        this(id, nombre, username, rol, activo, null, null);
    }

    public static UsuarioResponse desde(Usuario u) {
        return desde(u, null);
    }

    public static UsuarioResponse desde(Usuario u, String nombreUbicacion) {
        return new UsuarioResponse(u.getId(), u.getNombre(), u.getUsername(), u.getRol(), u.getActivo(),
                u.getUbicacionId(), nombreUbicacion);
    }
}
