package com.zapgest.backend.dto.dashboard;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

// GET /api/dashboard/resumen (pantalla de Inicio). Sin costos ni ganancias.
// ventasMes y ventasSemana son null para el Vendedor (decision: no ve montos); la pantalla muestra "—".
public record ResumenResponse(
        long totalPares,
        VentasMes ventasMes,
        long stockBajo,
        int umbralStockBajo,
        List<DiaVentas> ventasSemana,
        List<MasVendido> masVendidos) {

    public record VentasMes(BigDecimal total, long cantidad) {
    }

    public record DiaVentas(LocalDate fecha, BigDecimal total, long pares) {
    }
}
