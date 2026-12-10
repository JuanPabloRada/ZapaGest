package com.zapgest.backend.dto.dashboard;

// Un modelo entre los mas vendidos del mes. La consulta JPQL construye este registro directamente.
public record MasVendido(String marca, String modelo, String referencia, Long pares) {
}
