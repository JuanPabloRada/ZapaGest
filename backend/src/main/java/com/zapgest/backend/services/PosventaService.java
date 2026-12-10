package com.zapgest.backend.services;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.zapgest.backend.dto.venta.PosventaRequest;
import com.zapgest.backend.dto.venta.PosventaResponse;
import com.zapgest.backend.exceptions.RecursoNoEncontradoException;
import com.zapgest.backend.models.Posventa;
import com.zapgest.backend.models.TipoPosventa;
import com.zapgest.backend.models.Ubicacion;
import com.zapgest.backend.models.Usuario;
import com.zapgest.backend.models.VentaLinea;
import com.zapgest.backend.repositories.InventarioRepository;
import com.zapgest.backend.repositories.PosventaRepository;
import com.zapgest.backend.repositories.UbicacionRepository;
import com.zapgest.backend.repositories.UsuarioRepository;

// Devoluciones y garantias sobre una venta ya registrada. Solo Dueno y Administrador (SeguridadConfig).
// - DEVOLUCION: los pares vuelven al stock de la ubicacion elegida (ENTRADA) y se devuelve precio x cantidad.
// - GARANTIA: sale un par igual de reemplazo (SALIDA); el defectuoso no vuelve a venta y no se devuelve dinero.
// Entre las dos nunca se atienden mas pares de los que tuvo la linea.
@Service
public class PosventaService {

    private static final Long NEGOCIO_ID = 1L;
    static final int MAX_MOTIVO = 255;

    private final PosventaRepository posventaRepository;
    private final UbicacionRepository ubicacionRepository;
    private final UsuarioRepository usuarioRepository;
    private final InventarioRepository inventarioRepository;
    private final InventarioService inventarioService;
    private final MovimientoService movimientoService;

    public PosventaService(PosventaRepository posventaRepository, UbicacionRepository ubicacionRepository,
            UsuarioRepository usuarioRepository, InventarioRepository inventarioRepository,
            InventarioService inventarioService, MovimientoService movimientoService) {
        this.posventaRepository = posventaRepository;
        this.ubicacionRepository = ubicacionRepository;
        this.usuarioRepository = usuarioRepository;
        this.inventarioRepository = inventarioRepository;
        this.inventarioService = inventarioService;
        this.movimientoService = movimientoService;
    }

    @Transactional
    public PosventaResponse registrar(Long ventaId, PosventaRequest datos, String usernameActual) {
        if (datos == null || datos.lineaId() == null) {
            throw new IllegalArgumentException("Elige el producto de la venta.");
        }
        if (datos.tipo() == null) {
            throw new IllegalArgumentException("Elige si es devolución o garantía.");
        }
        if (datos.cantidad() == null || datos.cantidad() < 1) {
            throw new IllegalArgumentException("La cantidad debe ser de al menos 1 par.");
        }
        String motivo = datos.motivo() == null ? "" : datos.motivo().trim();
        if (motivo.isEmpty()) {
            throw new IllegalArgumentException("Escribe el motivo.");
        }
        if (motivo.length() > MAX_MOTIVO) {
            throw new IllegalArgumentException("El motivo no puede superar " + MAX_MOTIVO + " caracteres.");
        }

        VentaLinea linea = posventaRepository.lineaParaPosventa(ventaId, datos.lineaId(), NEGOCIO_ID)
                .orElseThrow(() -> new RecursoNoEncontradoException("No se encontró ese producto en la venta."));
        long atendidos = posventaRepository.cantidadAtendida(linea.getId());
        long quedan = linea.getCantidad() - atendidos;
        if (datos.cantidad() > quedan) {
            throw new IllegalArgumentException(quedan == 0
                    ? "Ese producto ya tuvo devolución o garantía por todos sus pares."
                    : "Solo quedan " + quedan + " par(es) de ese producto por devolver o cambiar.");
        }

        Long ubicacionId = datos.ubicacionId() != null ? datos.ubicacionId() : linea.getUbicacion().getId();
        Ubicacion ubicacion = ubicacionRepository.findByIdAndNegocioId(ubicacionId, NEGOCIO_ID)
                .orElseThrow(() -> new RecursoNoEncontradoException("No se encontró la ubicación."));
        if (!Boolean.TRUE.equals(ubicacion.getActiva())) {
            throw new IllegalArgumentException("La ubicación " + ubicacion.getNombre() + " está inactiva.");
        }
        Usuario usuario = usuarioRepository.findByUsername(usernameActual)
                .orElseThrow(() -> new IllegalStateException("No se encontró el usuario de la sesión."));

        int cantidad = datos.cantidad();
        BigDecimal monto = BigDecimal.ZERO;
        if (datos.tipo() == TipoPosventa.DEVOLUCION) {
            inventarioRepository.sumar(NEGOCIO_ID, linea.getVariante().getId(), ubicacion.getId(), cantidad);
            movimientoService.registrarEntrada(linea.getVariante(), ubicacion, cantidad, usuario);
            monto = linea.getPrecioUnitario().multiply(BigDecimal.valueOf(cantidad));
        } else {
            int hay = inventarioRepository.cantidadEn(linea.getVariante().getId(), ubicacion.getId()).orElse(0);
            if (cantidad > hay) {
                throw new IllegalArgumentException("No hay pares de reemplazo en " + ubicacion.getNombre()
                        + ": hay " + hay + ". Elige otra ubicación.");
            }
            inventarioService.restarStock(linea.getVariante().getId(), ubicacion.getId(), cantidad);
            movimientoService.registrarSalida(linea.getVariante(), ubicacion, cantidad, usuario);
        }

        Posventa p = new Posventa();
        p.setNegocioId(NEGOCIO_ID);
        p.setTipo(datos.tipo());
        p.setLinea(linea);
        p.setUbicacion(ubicacion);
        p.setCantidad(cantidad);
        p.setMontoDevuelto(monto);
        p.setMotivo(motivo);
        p.setUsuario(usuario);
        p.setFecha(Instant.now());
        return aRespuesta(posventaRepository.save(p));
    }

    @Transactional(readOnly = true)
    public List<PosventaResponse> deLaVenta(Long ventaId) {
        return posventaRepository.deLaVenta(ventaId, NEGOCIO_ID).stream().map(PosventaService::aRespuesta).toList();
    }

    static PosventaResponse aRespuesta(Posventa p) {
        VentaLinea l = p.getLinea();
        return new PosventaResponse(p.getId(), p.getTipo().name(), l.getVenta().getId(), l.getId(),
                VentaService.descripcion(l.getVariante()), p.getUbicacion().getId(), p.getUbicacion().getNombre(),
                p.getCantidad(), p.getMontoDevuelto(), p.getMotivo(), p.getUsuario().getNombre(), p.getFecha());
    }
}
