package com.zapgest.backend.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import com.zapgest.backend.dto.venta.LineaVentaRequest;
import com.zapgest.backend.dto.venta.VentaRequest;
import com.zapgest.backend.dto.venta.VentaResponse;
import com.zapgest.backend.exceptions.RecursoNoEncontradoException;
import com.zapgest.backend.models.Calidad;
import com.zapgest.backend.models.Color;
import com.zapgest.backend.models.Referencia;
import com.zapgest.backend.models.Rol;
import com.zapgest.backend.models.Talla;
import com.zapgest.backend.models.Ubicacion;
import com.zapgest.backend.models.Usuario;
import com.zapgest.backend.models.Variante;
import com.zapgest.backend.models.Venta;
import com.zapgest.backend.repositories.InventarioRepository;
import com.zapgest.backend.repositories.UbicacionRepository;
import com.zapgest.backend.exceptions.ConflictoStockException;
import com.zapgest.backend.repositories.UsuarioRepository;
import com.zapgest.backend.repositories.VarianteRepository;
import com.zapgest.backend.repositories.VentaRepository;

// HU-16: registrar una venta. Todo simulado (la resta segura de stock se prueba en TrasladoConcurrenciaTest).
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class VentaServiceTest {

    @Mock
    private VentaRepository ventaRepository;
    @Mock
    private VarianteRepository varianteRepository;
    @Mock
    private UbicacionRepository ubicacionRepository;
    @Mock
    private UsuarioRepository usuarioRepository;
    @Mock
    private InventarioService inventarioService;
    @Mock
    private MovimientoService movimientoService;
    @Mock
    private InventarioRepository inventarioRepository;

    private VentaService service;
    private Ubicacion apartamento;
    private Ubicacion local;
    private Variante airForce37;   // sugerido 250.000, minimo 200.000
    private Variante samba40;      // sugerido 300.000, minimo 260.000
    private Usuario vendedor;

    @BeforeEach
    void preparar() {
        service = new VentaService(ventaRepository, varianteRepository, ubicacionRepository, usuarioRepository,
                inventarioService, movimientoService, inventarioRepository);
        when(inventarioRepository.cantidadEn(anyLong(), anyLong())).thenReturn(Optional.of(1000));

        apartamento = ubicacion(1L, "Apartamento");
        local = ubicacion(2L, "Punto de venta");
        airForce37 = variante(10L, "Nike", "Air Force 1", "001", "Blanco", "37", "AAA", "250000", "200000");
        samba40 = variante(11L, "Adidas", "Samba OG", "002", "Negro", "40", "Original", "300000", "260000");

        vendedor = new Usuario();
        vendedor.setId(5L);
        vendedor.setUsername("vend1");
        vendedor.setRol(Rol.VENDEDOR);

        when(ubicacionRepository.findByIdAndNegocioId(1L, 1L)).thenReturn(Optional.of(apartamento));
        when(ubicacionRepository.findByIdAndNegocioId(2L, 1L)).thenReturn(Optional.of(local));
        when(varianteRepository.findById(10L)).thenReturn(Optional.of(airForce37));
        when(varianteRepository.findById(11L)).thenReturn(Optional.of(samba40));
        when(usuarioRepository.findByUsername("vend1")).thenReturn(Optional.of(vendedor));
        when(ventaRepository.save(any(Venta.class))).thenAnswer(i -> {
            Venta v = i.getArgument(0);
            v.setId(77L);
            return v;
        });
    }

    private static Ubicacion ubicacion(Long id, String nombre) {
        Ubicacion u = new Ubicacion();
        u.setId(id);
        u.setNegocioId(1L);
        u.setNombre(nombre);
        u.setActiva(true);
        return u;
    }

    private static Variante variante(Long id, String marca, String modelo, String codigo, String color, String talla,
            String calidad, String sugerido, String minimo) {
        Referencia r = new Referencia();
        r.setMarca(marca);
        r.setNombre(modelo);
        r.setCodigo(codigo);
        Color c = new Color();
        c.setNombre(color);
        Talla t = new Talla();
        t.setValor(new BigDecimal(talla));
        Calidad q = new Calidad();
        q.setNombre(calidad);
        Variante v = new Variante();
        v.setId(id);
        v.setNegocioId(1L);
        v.setReferencia(r);
        v.setColor(c);
        v.setTalla(t);
        v.setCalidad(q);
        v.setCostoAdquisicion(new BigDecimal("90000"));
        v.setPrecioSugerido(sugerido == null ? null : new BigDecimal(sugerido));
        v.setPrecioMinimo(minimo == null ? null : new BigDecimal(minimo));
        return v;
    }

    private static VentaRequest venta(LineaVentaRequest... lineas) {
        return new VentaRequest(List.of(lineas), "EFECTIVO");
    }

    private static LineaVentaRequest linea(Long variante, Long ubicacion, Integer cantidad, String precio) {
        return new LineaVentaRequest(variante, ubicacion, cantidad, precio == null ? null : new BigDecimal(precio));
    }

    // ---------- camino feliz ----------

    @Test
    void unaVentaDeVariasLineasYUbicacionesDescuentaYCalculaElTotal() {
        VentaResponse r = service.registrar(venta(
                linea(10L, 1L, 2, null),          // precio sugerido: 2 x 250.000
                linea(11L, 2L, 1, "280000")),     // precio cambiado, por encima del minimo
                "vend1");

        assertThat(r.id()).isEqualTo(77L);
        assertThat(r.total()).isEqualByComparingTo("780000");
        assertThat(r.pares()).isEqualTo(3);
        assertThat(r.fecha()).isNotNull();
        assertThat(r.lineas()).hasSize(2);
        assertThat(r.lineas().get(0).marca()).isEqualTo("Nike");
        assertThat(r.lineas().get(0).precioUnitario()).isEqualByComparingTo("250000");
        assertThat(r.lineas().get(0).subtotal()).isEqualByComparingTo("500000");
        assertThat(r.lineas().get(1).ubicacion()).isEqualTo("Punto de venta");

        verify(inventarioService).restarStock(10L, 1L, 2);
        verify(inventarioService).restarStock(11L, 2L, 1);
        verify(movimientoService).registrarSalida(airForce37, apartamento, 2, vendedor);
        verify(movimientoService).registrarSalida(samba40, local, 1, vendedor);
    }

    @Test
    void laMismaVarianteSePuedeSacarDeDosUbicaciones() {
        VentaResponse r = service.registrar(venta(linea(10L, 1L, 1, null), linea(10L, 2L, 1, null)), "vend1");

        assertThat(r.pares()).isEqualTo(2);
        verify(inventarioService).restarStock(10L, 1L, 1);
        verify(inventarioService).restarStock(10L, 2L, 1);
    }

    @Test
    void elPrecioIgualAlMinimoSiSePermite() {
        VentaResponse r = service.registrar(venta(linea(10L, 1L, 1, "200000")), "vend1");
        assertThat(r.total()).isEqualByComparingTo("200000");
    }

    @Test
    void elStockSeDescuentaEnOrdenFijoParaQueDosVentasNoSeTraben() {
        service.registrar(venta(linea(11L, 2L, 1, null), linea(10L, 1L, 1, null)), "vend1");

        InOrder orden = inOrder(inventarioService);
        orden.verify(inventarioService).restarStock(10L, 1L, 1);   // ubicacion 1 primero
        orden.verify(inventarioService).restarStock(11L, 2L, 1);
    }

    @Test
    void laVentaNoGuardaElCostoNiDatosDelVendedor() {
        VentaResponse r = service.registrar(venta(linea(10L, 1L, 1, null)), "vend1");
        String json = r.toString().toLowerCase();
        assertThat(json).doesNotContain("costo").doesNotContain("vend1").doesNotContain("90000");
    }

    // ---------- reglas ----------

    @Test
    void porDebajoDelMinimoSeBloqueaSinTocarElStock() {
        assertThatThrownBy(() -> service.registrar(venta(
                linea(10L, 1L, 1, null),
                linea(11L, 2L, 1, "259999.99")), "vend1"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("El precio de Adidas Samba OG · Negro · 40 · Original no puede ser menor que el mínimo (260000).");
        verifyNoInteractions(inventarioService, movimientoService);
        verify(ventaRepository, never()).save(any());
    }

    @Test
    void siUnaLineaNoTieneStockLaVentaEnteraFalla() {
        when(inventarioRepository.cantidadEn(11L, 2L)).thenReturn(Optional.of(1));

        assertThatThrownBy(() -> service.registrar(venta(linea(10L, 1L, 1, null), linea(11L, 2L, 5, null)), "vend1"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("No hay suficientes pares de Adidas Samba OG · Negro · 40 · Original en Punto de venta: hay 1.");
        verify(ventaRepository, never()).save(any());
        // La primera linea ya se habia descontado: la transaccion (@Transactional) la deshace al fallar
    }

    @Test
    void siOtraVentaSeLlevaElUltimoParEs409() {
        when(inventarioService.restarStock(10L, 1L, 1)).thenThrow(new IllegalArgumentException("no alcanza"));
        assertThatThrownBy(() -> service.registrar(venta(linea(10L, 1L, 1, null)), "vend1"))
                .isInstanceOf(ConflictoStockException.class);
        verify(ventaRepository, never()).save(any());
    }

    @Test
    void sinLineasOConMasDeCincuentaSeRechaza() {
        assertThatThrownBy(() -> service.registrar(null, "vend1")).hasMessage("Agrega al menos un producto a la venta.");
        assertThatThrownBy(() -> service.registrar(new VentaRequest(List.of()), "vend1"))
                .hasMessage("Agrega al menos un producto a la venta.");
        List<LineaVentaRequest> muchas = new ArrayList<>();
        for (long i = 0; i < 51; i++) {
            muchas.add(linea(10L, i, 1, null));
        }
        assertThatThrownBy(() -> service.registrar(new VentaRequest(muchas), "vend1"))
                .hasMessage("Una venta no puede tener mas de 50 lineas.");
        verifyNoInteractions(inventarioService);
    }

    @Test
    void cantidadesInvalidasSeRechazan() {
        for (Integer cantidad : new Integer[] { null, 0, -3 }) {
            assertThatThrownBy(() -> service.registrar(venta(linea(10L, 1L, cantidad, null)), "vend1"))
                    .hasMessage("La cantidad debe ser mayor que cero.");
        }
        assertThatThrownBy(() -> service.registrar(venta(linea(10L, 1L, 100_001, null)), "vend1"))
                .hasMessage("La cantidad no puede superar 100000 pares por línea.");
        verifyNoInteractions(inventarioService);
    }

    @Test
    void preciosInvalidosSeRechazan() {
        assertThatThrownBy(() -> service.registrar(venta(linea(10L, 1L, 1, "0")), "vend1"))
                .hasMessage("El precio debe ser mayor que cero.");
        assertThatThrownBy(() -> service.registrar(venta(linea(10L, 1L, 1, "-5")), "vend1"))
                .hasMessage("El precio debe ser mayor que cero.");
        assertThatThrownBy(() -> service.registrar(venta(linea(10L, 1L, 1, "250000.555")), "vend1"))
                .hasMessage("El precio no puede tener más de 2 decimales.");
        assertThatThrownBy(() -> service.registrar(venta(linea(10L, 1L, 1, "99999999999")), "vend1"))
                .hasMessage("El precio es demasiado grande.");
    }

    @Test
    void sinPrecioSugeridoHayQueEscribirElPrecio() {
        airForce37.setPrecioSugerido(null);
        assertThatThrownBy(() -> service.registrar(venta(linea(10L, 1L, 1, null)), "vend1"))
                .hasMessage("Nike Air Force 1 · Blanco · 37 · AAA no tiene precio sugerido: escribe el precio.");
    }

    @Test
    void unaLineaRepetidaSeRechaza() {
        assertThatThrownBy(() -> service.registrar(venta(linea(10L, 1L, 1, null), linea(10L, 1L, 2, null)), "vend1"))
                .hasMessage("El mismo producto y la misma ubicación están dos veces: súmalos en una sola línea.");
    }

    @Test
    void ubicacionInactivaOInexistenteYProductoInexistente() {
        local.setActiva(false);
        assertThatThrownBy(() -> service.registrar(venta(linea(10L, 2L, 1, null)), "vend1"))
                .hasMessage("La ubicación Punto de venta está inactiva.");
        when(ubicacionRepository.findByIdAndNegocioId(9L, 1L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.registrar(venta(linea(10L, 9L, 1, null)), "vend1"))
                .isInstanceOf(RecursoNoEncontradoException.class);
        when(varianteRepository.findById(99L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.registrar(venta(linea(99L, 1L, 1, null)), "vend1"))
                .isInstanceOf(RecursoNoEncontradoException.class)
                .hasMessage("No se encontró el producto.");
        verify(inventarioService, never()).restarStock(anyLong(), anyLong(), anyInt());
    }

    @Test
    void sinUbicacionOSinProductoSeRechaza() {
        assertThatThrownBy(() -> service.registrar(venta(linea(null, 1L, 1, null)), "vend1"))
                .hasMessage("Elige el producto de cada línea.");
        assertThatThrownBy(() -> service.registrar(venta(linea(10L, null, 1, null)), "vend1"))
                .hasMessage("Elige de qué ubicación sale cada producto.");
    }

    // ---------- metodo de pago ----------

    @Test
    void sinMetodoDePagoOConUnoInvalidoSeRechazaSinTocarElStock() {
        assertThatThrownBy(() -> service.registrar(new VentaRequest(List.of(linea(10L, 1L, 1, null)), null), "vend1"))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Elige el método de pago.");
        assertThatThrownBy(() -> service.registrar(new VentaRequest(List.of(linea(10L, 1L, 1, null)), "BITCOIN"), "vend1"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("El método de pago debe ser efectivo, transferencia o tarjeta.");
        verify(inventarioService, never()).restarStock(anyLong(), anyLong(), anyInt());
        verify(ventaRepository, never()).save(any());
    }

    @Test
    void elMetodoDePagoSeGuardaYVuelveEnElDetalle() {
        org.mockito.ArgumentCaptor<Venta> guardada = org.mockito.ArgumentCaptor.forClass(Venta.class);
        VentaResponse r = service.registrar(new VentaRequest(List.of(linea(10L, 1L, 1, null)), "tarjeta"), "vend1");
        assertThat(r.metodoPago()).isEqualTo("TARJETA");
        verify(ventaRepository).save(guardada.capture());
        assertThat(guardada.getValue().getMetodoPago()).isEqualTo(com.zapgest.backend.models.MetodoPago.TARJETA);

        when(ventaRepository.findByIdAndNegocioId(5L, 1L)).thenReturn(Optional.of(guardada.getValue()));
        assertThat(service.detalle(5L).metodoPago()).isEqualTo("TARJETA");
    }

    @Test
    void elCierreTraeLasVentasAgrupadasPorMetodo() {
        var porMetodo = List.of(
                new com.zapgest.backend.dto.venta.MetodoCierre(com.zapgest.backend.models.MetodoPago.EFECTIVO, 2L, new BigDecimal("500000")),
                new com.zapgest.backend.dto.venta.MetodoCierre(com.zapgest.backend.models.MetodoPago.TARJETA, 1L, new BigDecimal("300000")));
        when(ventaRepository.cierrePorUbicacion(any(), any(), any(), any())).thenReturn(List.of());
        when(ventaRepository.cierrePorMetodo(any(), any(), any(), any())).thenReturn(porMetodo);
        var cierre = service.cierre(java.time.LocalDate.of(2026, 12, 10), 1L);
        assertThat(cierre.porMetodo()).isEqualTo(porMetodo);
        verify(ventaRepository).cierrePorMetodo(any(), any(), any(), org.mockito.ArgumentMatchers.eq(1L));
    }
}
