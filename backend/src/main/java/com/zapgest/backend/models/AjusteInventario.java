package com.zapgest.backend.models;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

// Sprint 3 (observacion del profesor: el error humano existe): correccion del stock de UNA variante en UNA
// ubicacion. Queda registrado que cambio, de cuanto a cuanto, quien, cuando y por que. Ademas deja un
// movimiento ENTRADA o SALIDA por la diferencia, para que el historial (HU-08) siga cuadrando.
@Getter
@Setter
@Entity
@Table(name = "ajuste_inventario")
public class AjusteInventario {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "negocio_id", nullable = false)
    private Long negocioId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "variante_id", nullable = false)
    private Variante variante;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "ubicacion_id", nullable = false)
    private Ubicacion ubicacion;

    @Column(name = "cantidad_anterior", nullable = false)
    private Integer cantidadAnterior;

    @Column(name = "cantidad_nueva", nullable = false)
    private Integer cantidadNueva;

    @Column(nullable = false, length = 255)
    private String motivo;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    @Column(nullable = false)
    private Instant fecha;

    // Doc 6.1 ampliado: CANTIDAD (corregir cuantos hay) o RECLASIFICACION (los pares estaban registrados como
    // otra referencia/color/talla/calidad). null en filas viejas = CANTIDAD.
    @Column(length = 20)
    private String tipo;

    // Solo RECLASIFICACION: a que variante pasaron los pares. cantidadAnterior/Nueva son del ORIGEN.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "variante_destino_id")
    private Variante varianteDestino;
}
