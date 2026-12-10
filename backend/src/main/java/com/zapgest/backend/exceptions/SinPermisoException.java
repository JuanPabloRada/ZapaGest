package com.zapgest.backend.exceptions;

// El usuario tiene sesion pero no puede hacer ESTA accion sobre ESTE recurso
// (ej. despachar un traslado que no sale de su ubicacion). TrasladoErrores la convierte en 403 con { mensaje }.
public class SinPermisoException extends RuntimeException {
    public SinPermisoException(String mensaje) {
        super(mensaje);
    }
}
