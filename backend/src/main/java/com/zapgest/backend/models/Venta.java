package com.zapgest.backend.models;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

// HU-16: una venta del inventario propio. Puede tener varias lineas, y cada linea sale de una ubicacion.
// Decision del PO (Sprint 3): la venta NO guarda vendedor ni cliente; es para la contabilidad e
// inventario del negocio. Quien la registro queda en los movimientos de Salida (HU-08).
@Getter
@Setter
@Entity
@Table(name = "venta")
public class Venta {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "negocio_id", nullable = false)
    private Long negocioId;

    @Column(nullable = false)
    private Instant fecha;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal total;

    // Acepta null: las ventas registradas antes de este cambio no tienen metodo de pago
    @jakarta.persistence.Enumerated(jakarta.persistence.EnumType.STRING)
    @Column(name = "metodo_pago", length = 20)
    private MetodoPago metodoPago;

    @OneToMany(mappedBy = "venta", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<VentaLinea> lineas = new ArrayList<>();
}
