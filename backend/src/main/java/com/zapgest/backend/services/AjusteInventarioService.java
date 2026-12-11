package com.zapgest.backend.services;

import java.time.Instant;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.zapgest.backend.dto.inventario.AjusteRequest;
import com.zapgest.backend.dto.inventario.AjusteResponse;
import com.zapgest.backend.exceptions.RecursoNoEncontradoException;
import com.zapgest.backend.models.AjusteInventario;
import com.zapgest.backend.models.Ubicacion;
import com.zapgest.backend.models.Usuario;
import com.zapgest.backend.models.Variante;
import com.zapgest.backend.repositories.AjusteInventarioRepository;
import com.zapgest.backend.repositories.InventarioRepository;
import com.zapgest.backend.repositories.UbicacionRepository;
import com.zapgest.backend.repositories.UsuarioRepository;
import com.zapgest.backend.repositories.VarianteRepository;

// Sprint 3: corregir el stock cuando alguien se equivoco (ej. ingreso 100 pares en vez de 10).
// Solo Dueno y Administrador (SeguridadConfig). Todo en una transaccion y con la fila de inventario
// bloqueada, para que una venta o un traslado no cambien el stock mientras se corrige.
@Service
public class AjusteInventarioService {

    private static final Long NEGOCIO_ID = 1L; // por ahora solo existe el negocio 1
    static final int MAX_CANTIDAD = 100_000;
    static final int MAX_MOTIVO = 255;

    private final AjusteInventarioRepository ajusteRepository;
    private final InventarioRepository inventarioRepository;
    private final VarianteRepository varianteRepository;
    private final UbicacionRepository ubicacionRepository;
    private final UsuarioRepository usuarioRepository;
    private final MovimientoService movimientoService;

    public AjusteInventarioService(AjusteInventarioRepository ajusteRepository,
            InventarioRepository inventarioRepository, VarianteRepository varianteRepository,
            UbicacionRepository ubicacionRepository, UsuarioRepository usuarioRepository,
            MovimientoService movimientoService) {
        this.ajusteRepository = ajusteRepository;
        this.inventarioRepository = inventarioRepository;
        this.varianteRepository = varianteRepository;
        this.ubicacionRepository = ubicacionRepository;
        this.usuarioRepository = usuarioRepository;
        this.movimientoService = movimientoService;
    }

    @Transactional
    public AjusteResponse corregir(AjusteRequest datos, String usernameActual) {
        if (datos == null || datos.varianteId() == null) {
            throw new IllegalArgumentException("Elige el producto que vas a corregir.");
        }
        if (datos.ubicacionId() == null) {
            throw new IllegalArgumentException("Elige la ubicación que vas a corregir.");
        }
        if (datos.cantidadNueva() == null || datos.cantidadNueva() < 0) {
            throw new IllegalArgumentException("La cantidad correcta debe ser cero o más.");
        }
        if (datos.cantidadNueva() > MAX_CANTIDAD) {
            throw new IllegalArgumentException("La cantidad no puede superar " + MAX_CANTIDAD + " pares.");
        }
        String motivo = datos.motivo() == null ? "" : datos.motivo().trim();
        if (motivo.isEmpty()) {
            throw new IllegalArgumentException("Escribe el motivo de la corrección.");
        }
        if (motivo.length() > MAX_MOTIVO) {
            throw new IllegalArgumentException("El motivo no puede superar " + MAX_MOTIVO + " caracteres.");
        }

        Variante variante = varianteRepository.findById(datos.varianteId())
                .filter(v -> NEGOCIO_ID.equals(v.getNegocioId()))
                .orElseThrow(() -> new RecursoNoEncontradoException("No se encontró el producto."));
        Ubicacion ubicacion = ubicacionRepository.findByIdAndNegocioId(datos.ubicacionId(), NEGOCIO_ID)
                .orElseThrow(() -> new RecursoNoEncontradoException("No se encontró la ubicación."));
        if (!Boolean.TRUE.equals(ubicacion.getActiva())) {
            throw new IllegalArgumentException("La ubicación " + ubicacion.getNombre() + " está inactiva.");
        }
        Usuario usuario = usuarioRepository.findByUsername(usernameActual)
                .orElseThrow(() -> new IllegalStateException("No se encontró el usuario de la sesión."));

        // Lee y bloquea la fila: nadie mas cambia este stock hasta que termine la correccion
        int anterior = inventarioRepository.cantidadParaCorregir(variante.getId(), ubicacion.getId()).orElse(-1);
        int nueva = datos.cantidadNueva();
        if (anterior == nueva || (anterior == -1 && nueva == 0)) {
            throw new IllegalArgumentException("La cantidad correcta es igual a la que ya hay: no hay nada que corregir.");
        }
        if (anterior == -1) {
            // Nunca hubo stock de esa variante ahi: se crea la fila con la cantidad correcta
            inventarioRepository.sumar(NEGOCIO_ID, variante.getId(), ubicacion.getId(), nueva);
            anterior = 0;
        } else {
            inventarioRepository.fijarCantidad(variante.getId(), ubicacion.getId(), nueva);
        }

        int diferencia = nueva - anterior;
        if (diferencia > 0) {
            movimientoService.registrarEntrada(variante, ubicacion, diferencia, usuario);
        } else {
            movimientoService.registrarSalida(variante, ubicacion, -diferencia, usuario);
        }

        AjusteInventario ajuste = new AjusteInventario();
        ajuste.setNegocioId(NEGOCIO_ID);
        ajuste.setTipo("CANTIDAD");
        ajuste.setVariante(variante);
        ajuste.setUbicacion(ubicacion);
        ajuste.setCantidadAnterior(anterior);
        ajuste.setCantidadNueva(nueva);
        ajuste.setMotivo(motivo);
        ajuste.setUsuario(usuario);
        ajuste.setFecha(Instant.now());
        return aRespuesta(ajusteRepository.save(ajuste));
    }

    private VarianteService varianteService;

    @org.springframework.beans.factory.annotation.Autowired
    void setVarianteService(VarianteService varianteService) {
        this.varianteService = varianteService;
    }

    // Doc 6.1 ampliado: correccion de referencia/color/talla/calidad. No cambia el total de pares de la
    // ubicacion: salen N de la variante mal registrada (SALIDA) y entran N a la correcta (ENTRADA).
    @Transactional
    public AjusteResponse reclasificar(com.zapgest.backend.dto.inventario.ReclasificacionRequest datos, String usernameActual) {
        if (datos == null || datos.varianteId() == null) {
            throw new IllegalArgumentException("Elige el producto mal registrado.");
        }
        if (datos.ubicacionId() == null) {
            throw new IllegalArgumentException("Elige la ubicación.");
        }
        if (datos.cantidad() == null || datos.cantidad() < 1) {
            throw new IllegalArgumentException("La cantidad a corregir debe ser de al menos 1 par.");
        }
        if (datos.cantidad() > MAX_CANTIDAD) {
            throw new IllegalArgumentException("La cantidad no puede superar " + MAX_CANTIDAD + " pares.");
        }
        if (datos.referenciaId() == null || datos.colorId() == null || datos.tallaId() == null || datos.calidadId() == null) {
            throw new IllegalArgumentException("Elige la referencia, el color, la talla y la calidad correctos.");
        }
        String motivo = datos.motivo() == null ? "" : datos.motivo().trim();
        if (motivo.isEmpty()) {
            throw new IllegalArgumentException("Escribe el motivo de la corrección.");
        }
        if (motivo.length() > MAX_MOTIVO) {
            throw new IllegalArgumentException("El motivo no puede superar " + MAX_MOTIVO + " caracteres.");
        }

        Variante origen = varianteRepository.findById(datos.varianteId())
                .filter(v -> NEGOCIO_ID.equals(v.getNegocioId()))
                .orElseThrow(() -> new RecursoNoEncontradoException("No se encontró el producto."));
        Ubicacion ubicacion = ubicacionRepository.findByIdAndNegocioId(datos.ubicacionId(), NEGOCIO_ID)
                .orElseThrow(() -> new RecursoNoEncontradoException("No se encontró la ubicación."));
        if (!Boolean.TRUE.equals(ubicacion.getActiva())) {
            throw new IllegalArgumentException("La ubicación " + ubicacion.getNombre() + " está inactiva.");
        }
        Usuario usuario = usuarioRepository.findByUsername(usernameActual)
                .orElseThrow(() -> new IllegalStateException("No se encontró el usuario de la sesión."));
        Variante destino = varianteService.obtenerOCrear(datos.referenciaId(), datos.colorId(), datos.tallaId(),
                datos.calidadId());
        if (destino.getId().equals(origen.getId())) {
            throw new IllegalArgumentException("El producto correcto es el mismo que ya está registrado: no hay nada que corregir.");
        }

        // Lee y bloquea la fila del origen
        int hay = inventarioRepository.cantidadParaCorregir(origen.getId(), ubicacion.getId()).orElse(0);
        int cantidad = datos.cantidad();
        if (cantidad > hay) {
            throw new IllegalArgumentException("En " + ubicacion.getNombre() + " solo hay " + hay + " par(es) de "
                    + VentaService.descripcion(origen) + ".");
        }
        inventarioRepository.fijarCantidad(origen.getId(), ubicacion.getId(), hay - cantidad);
        inventarioRepository.sumar(NEGOCIO_ID, destino.getId(), ubicacion.getId(), cantidad);
        movimientoService.registrarSalida(origen, ubicacion, cantidad, usuario);
        movimientoService.registrarEntrada(destino, ubicacion, cantidad, usuario);

        AjusteInventario ajuste = new AjusteInventario();
        ajuste.setNegocioId(NEGOCIO_ID);
        ajuste.setTipo("RECLASIFICACION");
        ajuste.setVariante(origen);
        ajuste.setVarianteDestino(destino);
        ajuste.setUbicacion(ubicacion);
        ajuste.setCantidadAnterior(hay);
        ajuste.setCantidadNueva(hay - cantidad);
        ajuste.setMotivo(motivo);
        ajuste.setUsuario(usuario);
        ajuste.setFecha(Instant.now());
        return aRespuesta(ajusteRepository.save(ajuste));
    }

    @Transactional(readOnly = true)
    public List<AjusteResponse> listar() {
        return ajusteRepository.findTop100ByNegocioIdOrderByIdDesc(NEGOCIO_ID).stream()
                .map(AjusteInventarioService::aRespuesta).toList();
    }

    static AjusteResponse aRespuesta(AjusteInventario a) {
        Variante v = a.getVariante();
        return new AjusteResponse(a.getId(), v.getId(), v.getReferencia().getMarca(), v.getReferencia().getNombre(),
                v.getReferencia().getCodigo(), v.getColor().getNombre(), v.getTalla().comoTexto(),
                v.getCalidad().getNombre(), a.getUbicacion().getId(), a.getUbicacion().getNombre(),
                a.getCantidadAnterior(), a.getCantidadNueva(), a.getCantidadNueva() - a.getCantidadAnterior(),
                a.getMotivo(), a.getUsuario().getNombre(), a.getFecha(),
                a.getTipo() == null ? "CANTIDAD" : a.getTipo(),
                a.getVarianteDestino() == null ? null : VentaService.descripcion(a.getVarianteDestino()));
    }
}
