package com.zapgest.backend.repositories;

import java.time.Instant;
import java.util.List;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import com.zapgest.backend.dto.dashboard.MasVendido;
import com.zapgest.backend.models.Venta;

// Consultas de solo lectura para la pantalla de Inicio
public interface DashboardRepository extends Repository<Venta, Long> {

    // Pares en todas las ubicaciones activas
    @Query("""
            select coalesce(sum(i.cantidad), 0) from Inventario i join i.ubicacion u
            where i.negocioId = :negocioId and u.activa = true
            """)
    long totalPares(@Param("negocioId") Long negocioId);

    // Variantes que estan por acabarse: entre 1 y :umbral pares sumando todas las ubicaciones activas
    @Query(value = """
            SELECT COUNT(*) FROM (
                SELECT i.variante_id FROM inventario i JOIN ubicacion u ON u.id = i.ubicacion_id
                WHERE i.negocio_id = :negocioId AND u.activa = true
                GROUP BY i.variante_id
                HAVING SUM(i.cantidad) BETWEEN 1 AND :umbral
            ) bajas
            """, nativeQuery = true)
    long variantesConStockBajo(@Param("negocioId") Long negocioId, @Param("umbral") int umbral);

    // Cada venta del periodo: [fecha (Instant), total (BigDecimal), pares (Long)]
    @Query("""
            select v.fecha, v.total, (select coalesce(sum(l.cantidad), 0) from VentaLinea l where l.venta = v)
            from Venta v
            where v.negocioId = :negocioId and v.fecha >= :desde and v.fecha < :hasta
            """)
    List<Object[]> ventasEntre(@Param("negocioId") Long negocioId, @Param("desde") Instant desde,
            @Param("hasta") Instant hasta);

    // Top de modelos (referencias) por pares vendidos en el periodo
    @Query("""
            select new com.zapgest.backend.dto.dashboard.MasVendido(r.marca, r.nombre, r.codigo, sum(l.cantidad))
            from VentaLinea l join l.venta v join l.variante va join va.referencia r
            where v.negocioId = :negocioId and v.fecha >= :desde and v.fecha < :hasta
            group by r.id, r.marca, r.nombre, r.codigo
            order by sum(l.cantidad) desc, r.nombre
            """)
    List<MasVendido> masVendidos(@Param("negocioId") Long negocioId, @Param("desde") Instant desde,
            @Param("hasta") Instant hasta, Pageable pageable);
}
