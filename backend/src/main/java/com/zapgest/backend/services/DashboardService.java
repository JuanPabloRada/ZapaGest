package com.zapgest.backend.services;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.zapgest.backend.dto.dashboard.MasVendido;
import com.zapgest.backend.dto.dashboard.ResumenResponse;
import com.zapgest.backend.dto.dashboard.ResumenResponse.DiaVentas;
import com.zapgest.backend.dto.dashboard.ResumenResponse.VentasMes;
import com.zapgest.backend.models.Rol;
import com.zapgest.backend.models.Usuario;
import com.zapgest.backend.repositories.DashboardRepository;
import com.zapgest.backend.repositories.UsuarioRepository;

// Sprint 3 (propuesta C): resumen de la pantalla de Inicio.
// Decisiones: umbral de stock bajo = 5 pares por variante; "total" = pares; el Vendedor no ve montos.
@Service
public class DashboardService {

    private static final Long NEGOCIO_ID = 1L; // por ahora solo existe el negocio 1
    static final int UMBRAL_STOCK_BAJO = 5;
    static final int TOP_MAS_VENDIDOS = 5;

    private final DashboardRepository repository;
    private final UsuarioRepository usuarioRepository;

    public DashboardService(DashboardRepository repository, UsuarioRepository usuarioRepository) {
        this.repository = repository;
        this.usuarioRepository = usuarioRepository;
    }

    @Transactional(readOnly = true)
    public ResumenResponse resumen(String usernameActual) {
        return resumen(usernameActual, LocalDate.now(VentaService.ZONA));
    }

    // "hoy" llega como parametro para poder probarlo con una fecha fija
    @Transactional(readOnly = true)
    public ResumenResponse resumen(String usernameActual, LocalDate hoy) {
        Usuario usuario = usuarioRepository.findByUsername(usernameActual)
                .orElseThrow(() -> new IllegalStateException("No se encontró el usuario de la sesión."));
        boolean veMontos = usuario.getRol() != Rol.VENDEDOR;

        Instant inicioMes = hoy.withDayOfMonth(1).atStartOfDay(VentaService.ZONA).toInstant();
        Instant inicioSemana = hoy.minusDays(6).atStartOfDay(VentaService.ZONA).toInstant();
        Instant manana = hoy.plusDays(1).atStartOfDay(VentaService.ZONA).toInstant();

        long totalPares = repository.totalPares(NEGOCIO_ID);
        long stockBajo = repository.variantesConStockBajo(NEGOCIO_ID, UMBRAL_STOCK_BAJO);
        List<MasVendido> masVendidos = repository.masVendidos(NEGOCIO_ID, inicioMes, manana,
                PageRequest.of(0, TOP_MAS_VENDIDOS));

        VentasMes ventasMes = null;
        List<DiaVentas> semana = null;
        if (veMontos) {
            BigDecimal totalMes = BigDecimal.ZERO;
            long cantidadMes = 0;
            for (Object[] fila : repository.ventasEntre(NEGOCIO_ID, inicioMes, manana)) {
                totalMes = totalMes.add((BigDecimal) fila[1]);
                cantidadMes++;
            }
            ventasMes = new VentasMes(totalMes, cantidadMes);
            semana = semana(repository.ventasEntre(NEGOCIO_ID, inicioSemana, manana), hoy);
        }
        return new ResumenResponse(totalPares, ventasMes, stockBajo, UMBRAL_STOCK_BAJO, semana, masVendidos);
    }

    // Los ultimos 7 dias (de hace 6 dias a hoy), con ceros en los dias sin ventas
    static List<DiaVentas> semana(List<Object[]> ventas, LocalDate hoy) {
        Map<LocalDate, BigDecimal> totales = new LinkedHashMap<>();
        Map<LocalDate, Long> pares = new LinkedHashMap<>();
        for (int i = 6; i >= 0; i--) {
            totales.put(hoy.minusDays(i), BigDecimal.ZERO);
            pares.put(hoy.minusDays(i), 0L);
        }
        for (Object[] fila : ventas) {
            LocalDate dia = ((Instant) fila[0]).atZone(VentaService.ZONA).toLocalDate();
            if (totales.containsKey(dia)) {
                totales.merge(dia, (BigDecimal) fila[1], BigDecimal::add);
                pares.merge(dia, ((Number) fila[2]).longValue(), Long::sum);
            }
        }
        List<DiaVentas> dias = new ArrayList<>();
        totales.forEach((dia, total) -> dias.add(new DiaVentas(dia, total, pares.get(dia))));
        return dias;
    }
}
