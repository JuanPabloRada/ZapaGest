package com.zapgest.backend.dto.venta;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

// GET /api/ventas/cierre?fecha=&ubicacionId= : resumen del dia por ubicacion (version minima del cierre).
// Una venta que saca pares de dos ubicaciones cuenta en las dos filas; por eso "ventas" del total general
// se cuenta aparte (ventas distintas del dia) y no es la suma de las filas.
public record CierreCajaResponse(LocalDate fecha, List<CierreUbicacion> ubicaciones, long ventas, long pares,
        BigDecimal total, BigDecimal devuelto, BigDecimal neto,
        List<MetodoCierre> porMetodo) { // devuelto: dinero de devoluciones del dia; neto = total - devuelto
}
