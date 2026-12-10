package com.zapgest.backend.exceptions;

// Otra operacion se llevo las mismas unidades al mismo tiempo (ej. dos ventas por el ultimo par).
// VentaErrores la convierte en 409 Conflict con { mensaje }.
public class ConflictoStockException extends RuntimeException {
    public ConflictoStockException(String mensaje) {
        super(mensaje);
    }
}
