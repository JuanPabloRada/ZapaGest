package com.zapgest.backend.repositories;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.zapgest.backend.models.Posventa;
import com.zapgest.backend.models.VentaLinea;

import jakarta.persistence.LockModeType;

public interface PosventaRepository extends JpaRepository<Posventa, Long> {

    // Bloquea la linea: dos devoluciones al mismo tiempo no pueden pasarse de lo que se vendio
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from VentaLinea l join fetch l.venta v where l.id = :lineaId and v.id = :ventaId and v.negocioId = :negocioId")
    Optional<VentaLinea> lineaParaPosventa(@Param("ventaId") Long ventaId, @Param("lineaId") Long lineaId,
            @Param("negocioId") Long negocioId);

    @Query("select coalesce(sum(p.cantidad), 0) from Posventa p where p.linea.id = :lineaId")
    long cantidadAtendida(@Param("lineaId") Long lineaId);

    // Dinero devuelto en un rango (cierre de caja). ubicacionId null = todas
    @Query("select coalesce(sum(p.montoDevuelto), 0) from Posventa p where p.negocioId = :negocioId "
            + "and p.fecha >= :desde and p.fecha < :hasta and (:ubicacionId is null or p.ubicacion.id = :ubicacionId)")
    java.math.BigDecimal devueltoEntre(@Param("negocioId") Long negocioId, @Param("desde") java.time.Instant desde,
            @Param("hasta") java.time.Instant hasta, @Param("ubicacionId") Long ubicacionId);

    @Query("select p from Posventa p join fetch p.linea l join fetch l.variante join fetch p.ubicacion join fetch p.usuario "
            + "where l.venta.id = :ventaId and p.negocioId = :negocioId order by p.id")
    List<Posventa> deLaVenta(@Param("ventaId") Long ventaId, @Param("negocioId") Long negocioId);
}
