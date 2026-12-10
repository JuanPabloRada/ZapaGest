package com.zapgest.backend.exceptions;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

// Errores propios de las ventas. Va aparte para no tocar el ManejadorErrores compartido.
@RestControllerAdvice
public class VentaErrores {

    // Dos ventas pelearon por las mismas unidades y esta perdio: 409 con {"mensaje": "..."}
    @ExceptionHandler(ConflictoStockException.class)
    public ResponseEntity<Map<String, String>> conflictoStock(ConflictoStockException e) {
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(Map.of("mensaje", e.getMessage()));
    }
}
