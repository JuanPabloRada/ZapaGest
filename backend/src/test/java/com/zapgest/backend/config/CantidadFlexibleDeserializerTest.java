package com.zapgest.backend.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class CantidadFlexibleDeserializerTest {

    @Test
    void aceptaLosTresFormatosDeDiezMil() {
        assertThat(CantidadFlexibleDeserializer.interpretar("10000")).isEqualTo(10000);
        assertThat(CantidadFlexibleDeserializer.interpretar("10.000")).isEqualTo(10000);
        assertThat(CantidadFlexibleDeserializer.interpretar("10,000")).isEqualTo(10000);
    }

    @Test
    void aceptaCienMilYNumerosPequenos() {
        assertThat(CantidadFlexibleDeserializer.interpretar("100.000")).isEqualTo(100000);
        assertThat(CantidadFlexibleDeserializer.interpretar("100,000")).isEqualTo(100000);
        assertThat(CantidadFlexibleDeserializer.interpretar(" 12 ")).isEqualTo(12);
        assertThat(CantidadFlexibleDeserializer.interpretar("1.000.000")).isEqualTo(1000000);
    }

    @Test
    void rechazaDecimalesYFormatosRaros() {
        for (String malo : new String[] { "10.5", "10,5", "10.50", "1.50", "10.0000", "1,000.5",
                "1.000,000", "0.500", "-5", "abc", "", " ", "10 000", "99999999999" }) {
            assertThat(CantidadFlexibleDeserializer.interpretar(malo)).as(malo).isNull();
        }
        assertThat(CantidadFlexibleDeserializer.interpretar(null)).isNull();
    }
}
