package com.zapgest.backend.services;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.zapgest.backend.dto.traslado.TrasladoRequest;
import com.zapgest.backend.dto.traslado.TrasladoResponse;
import com.zapgest.backend.exceptions.EstadoNoPermitidoException;
import com.zapgest.backend.exceptions.RecursoNoEncontradoException;
import com.zapgest.backend.exceptions.SinPermisoException;
import com.zapgest.backend.models.EstadoTraslado;
import com.zapgest.backend.models.Rol;
import com.zapgest.backend.models.Traslado;
import com.zapgest.backend.models.Ubicacion;
import com.zapgest.backend.models.Usuario;
import com.zapgest.backend.models.Variante;
import com.zapgest.backend.repositories.InventarioRepository;
import com.zapgest.backend.repositories.TrasladoRepository;
import com.zapgest.backend.repositories.UbicacionRepository;
import com.zapgest.backend.repositories.UsuarioRepository;
import com.zapgest.backend.repositories.VarianteRepository;

// Traslados entre ubicaciones (Sprint 3). Flujo:
//   solicitar -> SOLICITADO     (no mueve stock)
//   despachar -> EN_MOVIMIENTO  (sale del origen, movimiento TRASLADO -N en el origen)
//   recibir   -> LLEGO          (entra al destino, movimiento TRASLADO +N en el destino)
//   cancelar  -> CANCELADO      (solo desde SOLICITADO)
//   rechazar  -> RECHAZADO      (solo desde EN_MOVIMIENTO; los pares vuelven al origen, movimiento TRASLADO +N en el origen)
// Cada accion corre en UNA transaccion: si algo falla, no queda nada a medias.
@Service
public class TrasladoService {

    private static final Long NEGOCIO_ID = 1L; // por ahora solo existe el negocio 1
    static final int MAX_CANTIDAD = 100_000;   // mismo tope que el ingreso de mercancia
    static final int MAX_MOTIVO = 255;

    private final TrasladoRepository trasladoRepository;
    private final UbicacionRepository ubicacionRepository;
    private final VarianteRepository varianteRepository;
    private final InventarioRepository inventarioRepository;
    private final UsuarioRepository usuarioRepository;
    private final InventarioService inventarioService;
    private final MovimientoService movimientoService;

    private VarianteService varianteService;

    // Para "llego otra referencia": obtiene o crea la variante que de verdad llego
    @org.springframework.beans.factory.annotation.Autowired
    void setVarianteService(VarianteService varianteService) {
        this.varianteService = varianteService;
    }

    public TrasladoService(TrasladoRepository trasladoRepository, UbicacionRepository ubicacionRepository,
            VarianteRepository varianteRepository, InventarioRepository inventarioRepository,
            UsuarioRepository usuarioRepository, InventarioService inventarioService,
            MovimientoService movimientoService) {
        this.trasladoRepository = trasladoRepository;
        this.ubicacionRepository = ubicacionRepository;
        this.varianteRepository = varianteRepository;
        this.inventarioRepository = inventarioRepository;
        this.usuarioRepository = usuarioRepository;
        this.inventarioService = inventarioService;
        this.movimientoService = movimientoService;
    }

    @Transactional(readOnly = true)
    public List<TrasladoResponse> listar() {
        return trasladoRepository.listar(NEGOCIO_ID).stream().map(TrasladoService::aRespuesta).toList();
    }

    @Transactional
    public TrasladoResponse solicitar(TrasladoRequest datos, String usernameActual) {
        if (datos == null) {
            throw new IllegalArgumentException("Faltan los datos del traslado.");
        }
        if (datos.origenId() == null) {
            throw new IllegalArgumentException("Elige el origen.");
        }
        if (datos.destinoId() == null) {
            throw new IllegalArgumentException("Elige el destino.");
        }
        if (Objects.equals(datos.origenId(), datos.destinoId())) {
            throw new IllegalArgumentException("El origen y el destino deben ser distintos.");
        }
        if (datos.varianteId() == null) {
            throw new IllegalArgumentException("Elige la variante que vas a trasladar.");
        }
        if (datos.cantidad() == null || datos.cantidad() <= 0) {
            throw new IllegalArgumentException("La cantidad debe ser mayor que cero.");
        }
        if (datos.cantidad() > MAX_CANTIDAD) {
            throw new IllegalArgumentException("La cantidad no puede superar " + MAX_CANTIDAD + " pares por traslado.");
        }

        Ubicacion origen = ubicacionActiva(datos.origenId(), "origen");
        Ubicacion destino = ubicacionActiva(datos.destinoId(), "destino");
        Usuario usuario = usuario(usernameActual);
        verificarUbicacion(usuario, "solicitar", origen.getId(), destino.getId());

        Variante variante = varianteRepository.findById(datos.varianteId())
                .filter(v -> NEGOCIO_ID.equals(v.getNegocioId()))
                .orElseThrow(() -> new RecursoNoEncontradoException("No se encontró la variante."));

        // Al solicitar solo se revisa que alcance; el stock se descuenta de verdad al despachar
        int hay = inventarioRepository.cantidadEn(variante.getId(), origen.getId()).orElse(0);
        if (datos.cantidad() > hay) {
            throw new IllegalArgumentException("No hay suficientes pares en el origen: hay " + hay + ".");
        }

        Traslado traslado = new Traslado();
        traslado.setNegocioId(NEGOCIO_ID);
        traslado.setOrigen(origen);
        traslado.setDestino(destino);
        traslado.setVariante(variante);
        traslado.setCantidad(datos.cantidad());
        traslado.setEstado(EstadoTraslado.SOLICITADO);
        traslado.setSolicitadoPor(usuario);
        traslado.setSolicitadoEn(Instant.now());
        return aRespuesta(trasladoRepository.save(traslado));
    }

    @Transactional
    public TrasladoResponse despachar(Long id, String usernameActual) {
        Traslado traslado = paraCambiar(id);
        Usuario usuario = usuario(usernameActual);
        verificarUbicacion(usuario, "despachar", traslado.getOrigen().getId(), traslado.getDestino().getId());
        if (traslado.getEstado() != EstadoTraslado.SOLICITADO) {
            throw new EstadoNoPermitidoException("Solo se puede despachar un traslado Solicitado.");
        }
        if (!Boolean.TRUE.equals(traslado.getOrigen().getActiva())) {
            throw new IllegalArgumentException("La ubicación de origen está inactiva.");
        }

        // Sale del origen (si ya no alcanza, falla y no cambia nada) y queda en transito
        inventarioService.restarStock(traslado.getVariante().getId(), traslado.getOrigen().getId(),
                traslado.getCantidad());
        movimientoService.registrarTraslado(traslado.getVariante(), traslado.getOrigen(),
                -traslado.getCantidad(), usuario);

        traslado.setEstado(EstadoTraslado.EN_MOVIMIENTO);
        traslado.setDespachadoPor(usuario);
        traslado.setDespachadoEn(Instant.now());
        return aRespuesta(trasladoRepository.save(traslado));
    }

    @Transactional
    public TrasladoResponse recibir(Long id, String usernameActual) {
        Traslado traslado = paraCambiar(id);
        Usuario usuario = usuario(usernameActual);
        verificarUbicacion(usuario, "recibir", traslado.getOrigen().getId(), traslado.getDestino().getId());
        if (traslado.getEstado() != EstadoTraslado.EN_MOVIMIENTO) {
            throw new EstadoNoPermitidoException("Solo se puede recibir un traslado En movimiento.");
        }

        // Entra al destino (sumarStock revisa que el destino siga activo)
        inventarioService.sumarStock(traslado.getVariante().getId(), traslado.getDestino().getId(),
                traslado.getCantidad());
        movimientoService.registrarTraslado(traslado.getVariante(), traslado.getDestino(),
                traslado.getCantidad(), usuario);

        traslado.setEstado(EstadoTraslado.LLEGO);
        traslado.setRecibidoPor(usuario);
        traslado.setRecibidoEn(Instant.now());
        return aRespuesta(trasladoRepository.save(traslado));
    }

    @Transactional
    public TrasladoResponse cancelar(Long id, String usernameActual) {
        Traslado traslado = paraCambiar(id);
        Usuario usuario = usuario(usernameActual);
        verificarUbicacion(usuario, "cancelar", traslado.getOrigen().getId(), traslado.getDestino().getId());
        if (traslado.getEstado() != EstadoTraslado.SOLICITADO) {
            throw new EstadoNoPermitidoException("Solo se puede cancelar un traslado Solicitado.");
        }
        traslado.setEstado(EstadoTraslado.CANCELADO);
        traslado.setCanceladoPor(usuario);
        traslado.setCanceladoEn(Instant.now());
        return aRespuesta(trasladoRepository.save(traslado));
    }

    // Doc Sprint Final 6.2: correccion de traslado. Llego una cantidad distinta (ej. mandaron 12 y se
    // registraron 10) o una referencia/color/talla/calidad distinta. Regla: lo que llego es lo que salio del origen.
    //   - Se deshace el despacho registrado en el origen (+enviado de la variante registrada)
    //   - Sale del origen lo que de verdad llego (-recibido de la variante recibida); si no alcanza, 400
    //   - Entra al destino lo que llego
    // El traslado conserva lo registrado (variante y cantidad) y guarda aparte lo recibido y el motivo.
    @Transactional
    public TrasladoResponse recibirConDiferencia(Long id, com.zapgest.backend.dto.traslado.RecepcionDiferenciaRequest datos,
            String usernameActual) {
        if (datos == null || datos.cantidadRecibida() == null || datos.cantidadRecibida() < 1) {
            throw new IllegalArgumentException("Escribe cuántos pares llegaron (al menos 1).");
        }
        if (datos.cantidadRecibida() > MAX_CANTIDAD) {
            throw new IllegalArgumentException("La cantidad no puede superar " + MAX_CANTIDAD + " pares.");
        }
        String motivo = datos.motivo() == null ? "" : datos.motivo().trim();
        if (motivo.isEmpty()) {
            throw new IllegalArgumentException("Escribe el motivo de la corrección.");
        }
        if (motivo.length() > MAX_MOTIVO) {
            throw new IllegalArgumentException("El motivo no puede superar " + MAX_MOTIVO + " caracteres.");
        }
        Traslado traslado = paraCambiar(id);
        Usuario usuario = usuario(usernameActual);
        verificarUbicacion(usuario, "recibir", traslado.getOrigen().getId(), traslado.getDestino().getId());
        if (traslado.getEstado() != EstadoTraslado.EN_MOVIMIENTO) {
            throw new EstadoNoPermitidoException("Solo se puede corregir la llegada de un traslado En movimiento.");
        }

        Variante enviada = traslado.getVariante();
        boolean otraVariante = datos.referenciaId() != null || datos.colorId() != null
                || datos.tallaId() != null || datos.calidadId() != null;
        Variante recibida = !otraVariante ? enviada : varianteService.obtenerOCrear(
                datos.referenciaId() != null ? datos.referenciaId() : enviada.getReferencia().getId(),
                datos.colorId() != null ? datos.colorId() : enviada.getColor().getId(),
                datos.tallaId() != null ? datos.tallaId() : enviada.getTalla().getId(),
                datos.calidadId() != null ? datos.calidadId() : enviada.getCalidad().getId());
        int cantidad = datos.cantidadRecibida();
        if (recibida.getId().equals(enviada.getId()) && cantidad == traslado.getCantidad()) {
            throw new IllegalArgumentException("Llegó lo mismo que se registró: usa Confirmar llegada.");
        }

        Ubicacion origen = traslado.getOrigen();
        // 1) Deshacer el despacho registrado
        inventarioService.sumarStock(enviada.getId(), origen.getId(), traslado.getCantidad());
        movimientoService.registrarTraslado(enviada, origen, traslado.getCantidad(), usuario);
        // 2) Sacar del origen lo que de verdad salio
        int hay = inventarioRepository.cantidadEn(recibida.getId(), origen.getId()).orElse(0);
        if (cantidad > hay) {
            throw new IllegalArgumentException("En " + origen.getNombre() + " el sistema solo tiene " + hay
                    + " par(es) de " + VentaService.descripcion(recibida)
                    + ". Corrige primero el inventario del origen y luego registra la llegada.");
        }
        inventarioService.restarStock(recibida.getId(), origen.getId(), cantidad);
        movimientoService.registrarTraslado(recibida, origen, -cantidad, usuario);
        // 3) Entra al destino lo que llego
        inventarioService.sumarStock(recibida.getId(), traslado.getDestino().getId(), cantidad);
        movimientoService.registrarTraslado(recibida, traslado.getDestino(), cantidad, usuario);

        traslado.setEstado(EstadoTraslado.LLEGO);
        traslado.setRecibidoPor(usuario);
        traslado.setRecibidoEn(Instant.now());
        traslado.setCantidadRecibida(cantidad);
        traslado.setVarianteRecibida(recibida);
        traslado.setMotivoCorreccion(motivo);
        return aRespuesta(trasladoRepository.save(traslado));
    }

    // Sprint 3: llego mercancia equivocada. El destino no la recibe: los pares vuelven al ORIGEN
    // y queda registrado quien, cuando y por que. Lo puede hacer cualquier Administrador (decision del PO).
    @Transactional
    public TrasladoResponse rechazar(Long id, String motivo, String usernameActual) {
        String limpio = motivo == null ? "" : motivo.trim();
        if (limpio.isEmpty()) {
            throw new IllegalArgumentException("Escribe el motivo del rechazo.");
        }
        if (limpio.length() > MAX_MOTIVO) {
            throw new IllegalArgumentException("El motivo no puede superar " + MAX_MOTIVO + " caracteres.");
        }
        Traslado traslado = paraCambiar(id);
        Usuario usuario = usuario(usernameActual);
        verificarUbicacion(usuario, "rechazar", traslado.getOrigen().getId(), traslado.getDestino().getId());
        if (traslado.getEstado() != EstadoTraslado.EN_MOVIMIENTO) {
            throw new EstadoNoPermitidoException("Solo se puede rechazar un traslado En movimiento.");
        }

        // Vuelve al origen (la ubicacion no se pudo desactivar mientras el traslado estaba pendiente)
        inventarioService.sumarStock(traslado.getVariante().getId(), traslado.getOrigen().getId(),
                traslado.getCantidad());
        movimientoService.registrarTraslado(traslado.getVariante(), traslado.getOrigen(),
                traslado.getCantidad(), usuario);

        traslado.setEstado(EstadoTraslado.RECHAZADO);
        traslado.setRechazadoPor(usuario);
        traslado.setRechazadoEn(Instant.now());
        traslado.setMotivoRechazo(limpio);
        return aRespuesta(trasladoRepository.save(traslado));
    }

    // ---------- ayudas ----------

    // Sprint 3 (decision del equipo): cada Administrador opera solo los traslados de SU ubicacion.
    //   solicitar / cancelar -> su ubicacion es el origen o el destino
    //   despachar            -> su ubicacion es el origen (de ahi salen los pares)
    //   recibir / rechazar   -> su ubicacion es el destino (ahi llegan)
    // El Dueño puede todo. Se revisa en el backend: la pantalla solo esconde botones.
    static void verificarUbicacion(Usuario usuario, String accion, Long origenId, Long destinoId) {
        if (usuario.getRol() == Rol.DUENO) {
            return;
        }
        // Doc Sprint Final 5.3 y 6.8: el rechazo de llegada lo puede hacer cualquier Administrador, desde cualquier ubicacion
        if ("rechazar".equals(accion) && usuario.getRol() == Rol.ADMIN) {
            return;
        }
        Long mia = usuario.getUbicacionId();
        if (mia == null) {
            throw new SinPermisoException("No tienes una ubicación asignada: pídele al Dueño que te asigne una.");
        }
        boolean permitido = switch (accion) {
            case "despachar" -> mia.equals(origenId);
            case "recibir" -> mia.equals(destinoId);
            default -> mia.equals(origenId) || mia.equals(destinoId);
        };
        if (!permitido) {
            throw new SinPermisoException(switch (accion) {
                case "despachar" -> "Solo puedes despachar traslados que salen de tu ubicación.";
                case "recibir" -> "Solo puedes confirmar la llegada de traslados que llegan a tu ubicación.";
                case "cancelar" -> "Solo puedes cancelar traslados que salen de tu ubicación o llegan a ella.";
                default -> "Solo puedes solicitar traslados que salen de tu ubicación o llegan a ella.";
            });
        }
    }

    private Traslado paraCambiar(Long id) {
        return trasladoRepository.buscarParaCambiar(id, NEGOCIO_ID)
                .orElseThrow(() -> new RecursoNoEncontradoException("El traslado no existe."));
    }

    private Ubicacion ubicacionActiva(Long id, String rol) {
        Ubicacion u = ubicacionRepository.findByIdAndNegocioId(id, NEGOCIO_ID)
                .orElseThrow(() -> new RecursoNoEncontradoException("No se encontró la ubicación de " + rol + "."));
        if (!Boolean.TRUE.equals(u.getActiva())) {
            throw new IllegalArgumentException("La ubicación de " + rol + " está inactiva.");
        }
        return u;
    }

    private Usuario usuario(String username) {
        return usuarioRepository.findByUsername(username)
                .orElseThrow(() -> new IllegalStateException("No se encontró el usuario de la sesión."));
    }

    static TrasladoResponse aRespuesta(Traslado t) {
        Variante v = t.getVariante();
        return new TrasladoResponse(
                t.getId(),
                t.getOrigen().getId(), t.getOrigen().getNombre(),
                t.getDestino().getId(), t.getDestino().getNombre(),
                v.getId(),
                v.getReferencia().getCodigo(),
                v.getReferencia().getNombre(),
                v.getColor().getNombre(),
                v.getTalla().comoTexto(),
                v.getCalidad().getNombre(),
                t.getCantidad(),
                t.getEstado().name(),
                t.getSolicitadoPor().getNombre(),
                t.getSolicitadoEn(),
                t.getDespachadoEn(),
                t.getRecibidoEn(),
                t.getCanceladoEn(),
                t.getRechazadoEn(),
                t.getMotivoRechazo(),
                t.getRechazadoPor() == null ? null : t.getRechazadoPor().getNombre(),
                v.getReferencia().getMarca(),
                t.getCantidadRecibida(),
                t.getVarianteRecibida() == null ? null : VentaService.descripcion(t.getVarianteRecibida()),
                t.getMotivoCorreccion());
    }
}
