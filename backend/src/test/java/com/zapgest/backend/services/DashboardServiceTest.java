package com.zapgest.backend.services;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

class DashboardServiceTest {

    @Test
    void laSemanaTraeSieteDiasConCerosDondeNoHuboVentas() {
        LocalDate hoy = LocalDate.of(2026, 12, 9);
        List<Object[]> ventas = List.<Object[]>of(new Object[] { java.time.Instant.parse("2026-12-09T17:00:00Z"), new BigDecimal("500000"), 2L });
        var semana = DashboardService.semana(ventas, hoy);
        assertThat(semana).hasSize(7);
        assertThat(semana.get(0).fecha()).isEqualTo(hoy.minusDays(6));
        assertThat(semana.get(0).pares()).isZero();
        assertThat(semana.get(6).pares()).isEqualTo(2L);
        assertThat(semana.get(6).total()).isEqualByComparingTo("500000");
    }
}
