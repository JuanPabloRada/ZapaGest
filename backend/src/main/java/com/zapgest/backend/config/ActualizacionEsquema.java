package com.zapgest.backend.config;

import java.util.Arrays;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import com.zapgest.backend.models.EstadoTraslado;

// Hibernate (ddl-auto=update) crea la columna traslado.estado con una regla CHECK que solo acepta los
// estados que existian ese dia, y despues NO la actualiza. En el Sprint 3 se agrego RECHAZADO, asi que
// esta clase reescribe esa regla al arrancar con TODOS los valores del enum. Es idempotente: correrla
// varias veces deja lo mismo. Si se agrega otro estado al enum, queda cubierto sin tocar nada aqui.
@Component
@Order(0)
public class ActualizacionEsquema implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(ActualizacionEsquema.class);

    private final JdbcTemplate jdbc;

    public ActualizacionEsquema(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void run(String... args) {
        // Los valores salen del enum del codigo, nunca de datos externos
        String valores = Arrays.stream(EstadoTraslado.values())
                .map(e -> "'" + e.name() + "'")
                .collect(Collectors.joining(", "));
        jdbc.execute("ALTER TABLE traslado DROP CONSTRAINT IF EXISTS traslado_estado_check");
        jdbc.execute("ALTER TABLE traslado ADD CONSTRAINT traslado_estado_check CHECK (estado IN (" + valores + "))");
        log.info("Regla de estados de traslado actualizada: {}", valores);
    }
}
