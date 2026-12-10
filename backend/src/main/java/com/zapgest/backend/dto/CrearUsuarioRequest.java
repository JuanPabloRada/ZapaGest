package com.zapgest.backend.dto;

import com.zapgest.backend.models.Rol;

// Lo que envia la pantalla para crear un usuario.
// ubicacionId: obligatorio para ADMIN y VENDEDOR; el DUENO no lleva (null).
public record CrearUsuarioRequest(String nombre, String username, String password, Rol rol, Long ubicacionId) {

    public CrearUsuarioRequest(String nombre, String username, String password, Rol rol) {
        this(nombre, username, password, rol, null);
    }
}
