package com.zapgest.backend.services;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.zapgest.backend.dto.venta.CierreCajaResponse;
import com.zapgest.backend.dto.venta.CierreUbicacion;
import com.zapgest.backend.dto.venta.DisponibleVentaResponse;
import com.zapgest.backend.dto.venta.LineaVentaRequest;
import com.zapgest.backend.dto.venta.LineaVentaResponse;
import com.zapgest.backend.dto.venta.VentaRequest;
import com.zapgest.backend.dto.venta.UbicacionStockResponse;
import com.zapgest.backend.dto.venta.VentaResponse;
import com.zapgest.backend.exceptions.ConflictoStockException;
import com.zapgest.backend.exceptions.RecursoNoEncontradoException;
import com.zapgest.backend.models.Inventario;
import com.zapgest.backend.models.Ubicacion;
import com.zapgest.backend.models.Usuario;
import com.zapgest.backend.models.Variante;
import com.zapgest.backend.models.Venta;
import com.zapgest.backend.models.VentaLinea;
import com.zapgest.backend.repositories.InventarioRepository;
import com.zapgest.backend.repositories.UbicacionRepository;
import com.zapgest.backend.repositories.UsuarioRepository;
import com.zapgest.backend.repositories.VarianteRepository;
import com.zapgest.backend.repositories.VentaRepository;

// HU-16: registrar una venta del inventario propio.
//   - Una o varias lineas; cada linea = variante + ubicacion de salida + cantidad + precio.
//   - Una misma venta puede sacar pares de varias ubicaciones (decision del PO).
//   - El precio arranca en el sugerido y se puede cambiar, pero nunca por debajo del minimo (RN-15).
//   - Todo en UNA transaccion: si una linea falla (sin stock, precio bajo...), no se descuenta nada.
//   - Cada linea deja un movimiento de SALIDA. La resta es la misma de los traslados: si dos ventas
//     piden el ultimo par a la vez, solo una lo consigue (HU-08).
//   - No guarda vendedor ni cliente (decision del PO).
@Service
public class VentaService {

    private static final Long NEGOCIO_ID = 1L; // por ahora solo existe el negocio 1
    static final int MAX_LINEAS = 50;
    static final int MAX_CANTIDAD = 100_000;
    static final BigDecimal MAX_PRECIO = new BigDecimal("9999999999.99"); // cabe en la columna (12,2)
    static final int TAMANO_PAGINA_MAXIMO = 100;
    // El negocio esta en Colombia: "hoy", "este dia" y los filtros por fecha se cuentan en su hora local
    public static final ZoneId ZONA = ZoneId.of("America/Bogota");

    private final VentaRepository ventaRepository;
    private final VarianteRepository varianteRepository;
    private final UbicacionRepository ubicacionRepository;
    private final UsuarioRepository usuarioRepository;
    private final InventarioService inventarioService;
    private final MovimientoService movimientoService;
    private final InventarioRepository inventarioRepository;
    private com.zapgest.backend.repositories.PosventaRepository posventaRepository;

    // Para restar las devoluciones del dia en el cierre de caja
    @org.springframework.beans.factory.annotation.Autowired
    void setPosventaRepository(com.zapgest.backend.repositories.PosventaRepository posventaRepository) {
        this.posventaRepository = posventaRepository;
    }

    public VentaService(VentaRepository ventaRepository, VarianteRepository varianteRepository,
            UbicacionRepository ubicacionRepository, UsuarioRepository usuarioRepository,
            InventarioService inventarioService, MovimientoService movimientoService,
            InventarioRepository inventarioRepository) {
        this.inventarioRepository = inventarioRepository;
        this.ventaRepository = ventaRepository;
        this.varianteRepository = varianteRepository;
        this.ubicacionRepository = ubicacionRepository;
        this.usuarioRepository = usuarioRepository;
        this.inventarioService = inventarioService;
        this.movimientoService = movimientoService;
    }

    @Transactional
    public VentaResponse registrar(VentaRequest datos, String usernameActual) {
        if (datos == null || datos.lineas() == null || datos.lineas().isEmpty()) {
            throw new IllegalArgumentException("Agrega al menos un producto a la venta.");
        }
        if (datos.lineas().size() > MAX_LINEAS) {
            throw new IllegalArgumentException("Una venta no puede tener mas de " + MAX_LINEAS + " lineas.");
        }

        com.zapgest.backend.models.MetodoPago metodo = metodoPago(datos.metodoPago());

        // 1) Revisar TODAS las lineas antes de tocar el stock
        Set<String> vistas = new HashSet<>();
        List<VentaLinea> lineas = new ArrayList<>();
        for (LineaVentaRequest l : datos.lineas()) {
            lineas.add(validarLinea(l, vistas));
        }
        Usuario usuario = usuarioRepository.findByUsername(usernameActual)
                .orElseThrow(() -> new IllegalStateException("No se encontró el usuario de la sesión."));

        // 2) Descontar en un orden fijo (ubicacion, variante): dos ventas simultaneas bloquean las filas
        //    de inventario en el mismo orden y no se quedan esperando una a la otra.
        List<VentaLinea> enOrden = new ArrayList<>(lineas);
        enOrden.sort(Comparator.comparing((VentaLinea l) -> l.getUbicacion().getId())
                .thenComparing(l -> l.getVariante().getId()));
        for (VentaLinea l : enOrden) {
            try {
                inventarioService.restarStock(l.getVariante().getId(), l.getUbicacion().getId(), l.getCantidad());
            } catch (IllegalArgumentException otraOperacion) {
                // Al revisar si habia stock y al descontarlo, otra venta (o un traslado) se llevo esos pares:
                // 409, y la transaccion se deshace entera (nada de esta venta queda descontado)
                throw new ConflictoStockException("Otra venta se llevó los pares de " + descripcion(l.getVariante())
                        + " en " + l.getUbicacion().getNombre()
                        + " al mismo tiempo. Revisa la disponibilidad e intenta de nuevo.");
            }
            movimientoService.registrarSalida(l.getVariante(), l.getUbicacion(), l.getCantidad(), usuario);
        }

        // 3) Guardar la venta con el precio usado en cada linea
        Venta venta = new Venta();
        venta.setNegocioId(NEGOCIO_ID);
        venta.setFecha(Instant.now());
        BigDecimal total = BigDecimal.ZERO;
        for (VentaLinea l : lineas) {
            l.setVenta(venta);
            venta.getLineas().add(l);
            total = total.add(l.getSubtotal());
        }
        venta.setTotal(total);
        venta.setMetodoPago(metodo);
        return aRespuesta(ventaRepository.save(venta));
    }

    @Transactional(readOnly = true)
    public List<VentaResponse> listar() {
        return ventaRepository.findTop100ByNegocioIdOrderByIdDesc(NEGOCIO_ID).stream()
                .map(VentaService::aRespuesta).toList();
    }

    // HU-16: lo que se puede vender ahora (variantes con stock, agrupadas, con sus ubicaciones). Sin costos.
    @Transactional(readOnly = true)
    public List<DisponibleVentaResponse> disponibles() {
        Map<Long, List<Inventario>> porVariante = new LinkedHashMap<>();
        for (Inventario fila : inventarioRepository.disponiblesParaVender(NEGOCIO_ID)) {
            porVariante.computeIfAbsent(fila.getVariante().getId(), k -> new ArrayList<>()).add(fila);
        }
        return porVariante.values().stream().map(filas -> {
            Variante v = filas.get(0).getVariante();
            List<UbicacionStockResponse> ubicaciones = filas.stream()
                    .map(f -> new UbicacionStockResponse(f.getUbicacion().getId(), f.getUbicacion().getNombre(),
                            f.getCantidad()))
                    .toList();
            int total = ubicaciones.stream().mapToInt(UbicacionStockResponse::cantidad).sum();
            return new DisponibleVentaResponse(v.getId(), v.getReferencia().getCodigo(), v.getReferencia().getMarca(),
                    v.getReferencia().getNombre(), v.getColor().getNombre(), v.getTalla().comoTexto(),
                    v.getCalidad().getNombre(), v.getPrecioSugerido(), v.getPrecioMinimo(), total, ubicaciones);
        }).toList();
    }

    // Propuesta A: historial de ventas con filtros. desde/hasta son dias completos en hora de Colombia
    // (incluidos); sin fechas trae todo. La mas nueva primero.
    @Transactional(readOnly = true)
    public Page<VentaResponse> historial(LocalDate desde, LocalDate hasta, Long ubicacionId, int pagina, int tamano) {
        if (pagina < 0) {
            throw new IllegalArgumentException("La página no puede ser negativa.");
        }
        if (tamano < 1) {
            throw new IllegalArgumentException("El tamaño de página debe ser al menos 1.");
        }
        if (desde != null && hasta != null && desde.isAfter(hasta)) {
            throw new IllegalArgumentException("La fecha inicial no puede ser posterior a la final.");
        }
        Instant inicio = desde == null ? Instant.EPOCH : desde.atStartOfDay(ZONA).toInstant();
        Instant fin = hasta == null ? Instant.parse("9999-12-31T00:00:00Z") : hasta.plusDays(1).atStartOfDay(ZONA).toInstant();
        return ventaRepository.historial(NEGOCIO_ID, inicio, fin, ubicacionId,
                PageRequest.of(pagina, Math.min(tamano, TAMANO_PAGINA_MAXIMO))).map(VentaService::aRespuesta);
    }

    @Transactional(readOnly = true)
    public VentaResponse detalle(Long id) {
        return ventaRepository.findByIdAndNegocioId(id, NEGOCIO_ID).map(VentaService::aRespuesta)
                .orElseThrow(() -> new RecursoNoEncontradoException("No se encontró la venta."));
    }

    // Propuesta B (version minima): resumen de UN dia, por ubicacion. Sin fecha = hoy en Colombia.
    @Transactional(readOnly = true)
    public CierreCajaResponse cierre(LocalDate fecha, Long ubicacionId) {
        LocalDate dia = fecha == null ? LocalDate.now(ZONA) : fecha;
        Instant inicio = dia.atStartOfDay(ZONA).toInstant();
        Instant fin = dia.plusDays(1).atStartOfDay(ZONA).toInstant();
        List<CierreUbicacion> filas = ventaRepository.cierrePorUbicacion(NEGOCIO_ID, inicio, fin, ubicacionId);
        long pares = filas.stream().mapToLong(f -> f.pares() == null ? 0 : f.pares()).sum();
        BigDecimal total = filas.stream().map(f -> f.total() == null ? BigDecimal.ZERO : f.total())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        long ventas = ventaRepository.ventasDistintas(NEGOCIO_ID, inicio, fin, ubicacionId);
        BigDecimal devuelto = posventaRepository == null ? BigDecimal.ZERO
                : posventaRepository.devueltoEntre(NEGOCIO_ID, inicio, fin, ubicacionId);
        return new CierreCajaResponse(dia, filas, ventas, pares, total, devuelto, total.subtract(devuelto),
                ventaRepository.cierrePorMetodo(NEGOCIO_ID, inicio, fin, ubicacionId));
    }

    // ---------- ayudas ----------

    static com.zapgest.backend.models.MetodoPago metodoPago(String texto) {
        if (texto == null || texto.isBlank()) {
            throw new IllegalArgumentException("Elige el método de pago.");
        }
        try {
            return com.zapgest.backend.models.MetodoPago.valueOf(texto.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("El método de pago debe ser efectivo, transferencia o tarjeta.");
        }
    }

    private VentaLinea validarLinea(LineaVentaRequest l, Set<String> vistas) {
        if (l == null || l.varianteId() == null) {
            throw new IllegalArgumentException("Elige el producto de cada línea.");
        }
        if (l.ubicacionId() == null) {
            throw new IllegalArgumentException("Elige de qué ubicación sale cada producto.");
        }
        if (l.cantidad() == null || l.cantidad() <= 0) {
            throw new IllegalArgumentException("La cantidad debe ser mayor que cero.");
        }
        if (l.cantidad() > MAX_CANTIDAD) {
            throw new IllegalArgumentException("La cantidad no puede superar " + MAX_CANTIDAD + " pares por línea.");
        }
        if (!vistas.add(l.varianteId() + "-" + l.ubicacionId())) {
            throw new IllegalArgumentException("El mismo producto y la misma ubicación están dos veces: súmalos en una sola línea.");
        }

        Variante variante = varianteRepository.findById(l.varianteId())
                .filter(v -> NEGOCIO_ID.equals(v.getNegocioId()))
                .orElseThrow(() -> new RecursoNoEncontradoException("No se encontró el producto."));
        Ubicacion ubicacion = ubicacionRepository.findByIdAndNegocioId(l.ubicacionId(), NEGOCIO_ID)
                .orElseThrow(() -> new RecursoNoEncontradoException("No se encontró la ubicación."));
        if (!Boolean.TRUE.equals(ubicacion.getActiva())) {
            throw new IllegalArgumentException("La ubicación " + ubicacion.getNombre() + " está inactiva.");
        }

        // Lo que hay ahora en esa ubicacion: si no alcanza es un 400 normal. La resta segura de despues
        // solo falla (409) si otra operacion se lleva los pares en este mismo instante.
        int hay = inventarioRepository.cantidadEn(variante.getId(), ubicacion.getId()).orElse(0);
        if (l.cantidad() > hay) {
            throw new IllegalArgumentException("No hay suficientes pares de " + descripcion(variante) + " en "
                    + ubicacion.getNombre() + ": hay " + hay + ".");
        }

        BigDecimal precio = l.precioUnitario() != null ? l.precioUnitario() : variante.getPrecioSugerido();
        if (precio == null) {
            throw new IllegalArgumentException(descripcion(variante) + " no tiene precio sugerido: escribe el precio.");
        }
        if (precio.signum() <= 0) {
            throw new IllegalArgumentException("El precio debe ser mayor que cero.");
        }
        if (precio.scale() > 2 && precio.stripTrailingZeros().scale() > 2) {
            throw new IllegalArgumentException("El precio no puede tener más de 2 decimales.");
        }
        if (precio.compareTo(MAX_PRECIO) > 0) {
            throw new IllegalArgumentException("El precio es demasiado grande.");
        }
        precio = precio.setScale(2, RoundingMode.UNNECESSARY);
        // RN-15: nunca por debajo del precio minimo de la variante
        if (variante.getPrecioMinimo() != null && precio.compareTo(variante.getPrecioMinimo()) < 0) {
            throw new IllegalArgumentException("El precio de " + descripcion(variante) + " no puede ser menor que el mínimo ("
                    + variante.getPrecioMinimo().stripTrailingZeros().toPlainString() + ").");
        }

        VentaLinea linea = new VentaLinea();
        linea.setVariante(variante);
        linea.setUbicacion(ubicacion);
        linea.setCantidad(l.cantidad());
        linea.setPrecioUnitario(precio);
        linea.setSubtotal(precio.multiply(BigDecimal.valueOf(l.cantidad())));
        return linea;
    }

    // "Nike Air Force 1 · Blanco · 37 · AAA": marca y modelo primero (observacion del profesor)
    static String descripcion(Variante v) {
        String marca = v.getReferencia().getMarca();
        String modelo = (marca == null || marca.isBlank() ? "" : marca + " ") + v.getReferencia().getNombre();
        return modelo + " · " + v.getColor().getNombre() + " · " + v.getTalla().comoTexto() + " · "
                + v.getCalidad().getNombre();
    }

    static VentaResponse aRespuesta(Venta venta) {
        List<LineaVentaResponse> lineas = venta.getLineas().stream().map(l -> {
            Variante v = l.getVariante();
            return new LineaVentaResponse(
                    v.getId(),
                    v.getReferencia().getMarca(),
                    v.getReferencia().getNombre(),
                    v.getReferencia().getCodigo(),
                    v.getColor().getNombre(),
                    v.getTalla().comoTexto(),
                    v.getCalidad().getNombre(),
                    l.getUbicacion().getId(),
                    l.getUbicacion().getNombre(),
                    l.getCantidad(),
                    l.getPrecioUnitario(),
                    l.getSubtotal(),
                    l.getId());
        }).toList();
        int pares = venta.getLineas().stream().mapToInt(VentaLinea::getCantidad).sum();
        return new VentaResponse(venta.getId(), venta.getFecha(), venta.getTotal(), pares, lineas, venta.getMetodoPago() == null ? null : venta.getMetodoPago().name());
    }
}
