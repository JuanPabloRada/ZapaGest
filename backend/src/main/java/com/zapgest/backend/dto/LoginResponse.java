package com.zapgest.backend.dto;

import com.zapgest.backend.models.Rol;
import com.zapgest.backend.models.Usuario;

// ubicacionId viaja en la sesion: la pantalla de traslados la usa para mostrar solo las acciones permitidas.
// La regla real la aplica el backend (TrasladoService).
public record LoginResponse(String token, UsuarioAutenticado usuario) {

    public static LoginResponse desde(String token, Usuario usuario) {
        return new LoginResponse(token, new UsuarioAutenticado(usuario.getId(), usuario.getNombre(),
                usuario.getUsername(), usuario.getRol(), usuario.getUbicacionId()));
    }

    public record UsuarioAutenticado(Long id, String nombre, String username, Rol rol, Long ubicacionId) {
    }
}
