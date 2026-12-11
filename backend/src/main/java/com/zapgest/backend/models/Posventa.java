package com.zapgest.backend.models;

import java.math.BigDecimal;
import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

// Devolucion o garantia sobre una linea de una venta. Queda quien, cuando, por que y cuanto dinero se devolvio.
@Getter
@Setter
@Entity
@Table(name = "posventa")
public class Posventa {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "negocio_id", nullable = false)
    private Long negocioId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TipoPosventa tipo;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "venta_linea_id", nullable = false)
    private VentaLinea linea;

    // Donde vuelven los pares (devolucion) o de donde sale el par de reemplazo (garantia)
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ubicacion_id", nullable = false)
    private Ubicacion ubicacion;

    @Column(nullable = false)
    private Integer cantidad;

    @Column(name = "monto_devuelto", nullable = false, precision = 14, scale = 2)
    private BigDecimal montoDevuelto;

    @Column(nullable = false, length = 255)
    private String motivo;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    @Column(nullable = false)
    private Instant fecha;
}
