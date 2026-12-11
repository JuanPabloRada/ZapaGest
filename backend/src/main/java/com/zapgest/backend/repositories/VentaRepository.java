package com.zapgest.backend.repositories;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.zapgest.backend.dto.venta.CierreUbicacion;
import com.zapgest.backend.models.Venta;

public interface VentaRepository extends JpaRepository<Venta, Long> {

    // Las ultimas 100 ventas, la mas nueva primero
    List<Venta> findTop100ByNegocioIdOrderByIdDesc(Long negocioId);

    Optional<Venta> findByIdAndNegocioId(Long id, Long negocioId);

    // Historial (Sprint 3, propuesta A): entre dos instantes y, si se pide, solo las que sacaron pares de una ubicacion
    @Query(value = """
            select v from Venta v
            where v.negocioId = :negocioId and v.fecha >= :desde and v.fecha < :hasta
              and (:ubicacionId is null or exists
                   (select 1 from VentaLinea l where l.venta = v and l.ubicacion.id = :ubicacionId))
            order by v.fecha desc, v.id desc
            """,
            countQuery = """
            select count(v) from Venta v
            where v.negocioId = :negocioId and v.fecha >= :desde and v.fecha < :hasta
              and (:ubicacionId is null or exists
                   (select 1 from VentaLinea l where l.venta = v and l.ubicacion.id = :ubicacionId))
            """)
    Page<Venta> historial(@Param("negocioId") Long negocioId, @Param("desde") Instant desde,
            @Param("hasta") Instant hasta, @Param("ubicacionId") Long ubicacionId, Pageable pageable);

    // Cierre de caja minimo (propuesta B): por ubicacion, sumando las lineas que salieron de ella ese dia
    @Query("""
            select new com.zapgest.backend.dto.venta.CierreUbicacion(
                u.id, u.nombre, count(distinct v.id), sum(l.cantidad), sum(l.subtotal))
            from VentaLinea l join l.venta v join l.ubicacion u
            where v.negocioId = :negocioId and v.fecha >= :desde and v.fecha < :hasta
              and (:ubicacionId is null or u.id = :ubicacionId)
            group by u.id, u.nombre
            order by u.nombre
            """)
    List<CierreUbicacion> cierrePorUbicacion(@Param("negocioId") Long negocioId, @Param("desde") Instant desde,
            @Param("hasta") Instant hasta, @Param("ubicacionId") Long ubicacionId);

    // Cierre por metodo de pago (las ventas viejas sin metodo no salen aqui)
    @Query("""
            select new com.zapgest.backend.dto.venta.MetodoCierre(v.metodoPago, count(distinct v.id), sum(l.subtotal))
            from VentaLinea l join l.venta v
            where v.negocioId = :negocioId and v.fecha >= :desde and v.fecha < :hasta and v.metodoPago is not null
              and (:ubicacionId is null or l.ubicacion.id = :ubicacionId)
            group by v.metodoPago
            """)
    List<com.zapgest.backend.dto.venta.MetodoCierre> cierrePorMetodo(@Param("negocioId") Long negocioId,
            @Param("desde") Instant desde, @Param("hasta") Instant hasta, @Param("ubicacionId") Long ubicacionId);

    // Ventas distintas del dia (una venta con dos ubicaciones cuenta una sola vez)
    @Query("""
            select count(distinct v.id) from VentaLinea l join l.venta v
            where v.negocioId = :negocioId and v.fecha >= :desde and v.fecha < :hasta
              and (:ubicacionId is null or l.ubicacion.id = :ubicacionId)
            """)
    long ventasDistintas(@Param("negocioId") Long negocioId, @Param("desde") Instant desde,
            @Param("hasta") Instant hasta, @Param("ubicacionId") Long ubicacionId);
}
