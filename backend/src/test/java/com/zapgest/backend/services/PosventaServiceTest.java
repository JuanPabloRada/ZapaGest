package com.zapgest.backend.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import com.zapgest.backend.dto.venta.PosventaRequest;
import com.zapgest.backend.dto.venta.PosventaResponse;
import com.zapgest.backend.models.Posventa;
import com.zapgest.backend.models.TipoPosventa;
import com.zapgest.backend.models.Ubicacion;
import com.zapgest.backend.models.Usuario;
import com.zapgest.backend.models.Variante;
import com.zapgest.backend.models.Venta;
import com.zapgest.backend.models.VentaLinea;
import com.zapgest.backend.repositories.InventarioRepository;
import com.zapgest.backend.repositories.PosventaRepository;
import com.zapgest.backend.repositories.UbicacionRepository;
import com.zapgest.backend.repositories.UsuarioRepository;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PosventaServiceTest {

    @Mock private PosventaRepository posventaRepository;
    @Mock private UbicacionRepository ubicacionRepository;
    @Mock private UsuarioRepository usuarioRepository;
    @Mock private InventarioRepository inventarioRepository;
    @Mock private InventarioService inventarioService;
    @Mock private MovimientoService movimientoService;

    private PosventaService service;
    private Variante variante;

    @BeforeEach
    void preparar() {
        service = new PosventaService(posventaRepository, ubicacionRepository, usuarioRepository,
                inventarioRepository, inventarioService, movimientoService);
        Venta venta = new Venta();
        venta.setId(7L);
        Ubicacion local = new Ubicacion();
        local.setId(2L);
        local.setNombre("Local");
        local.setActiva(true);
        variante = mock(Variante.class, RETURNS_DEEP_STUBS);
        when(variante.getId()).thenReturn(10L);
        VentaLinea linea = new VentaLinea();
        linea.setId(70L);
        linea.setVenta(venta);
        linea.setVariante(variante);
        linea.setUbicacion(local);
        linea.setCantidad(2);
        linea.setPrecioUnitario(new BigDecimal("250000"));
        when(posventaRepository.lineaParaPosventa(7L, 70L, 1L)).thenReturn(Optional.of(linea));
        when(posventaRepository.cantidadAtendida(70L)).thenReturn(0L);
        when(ubicacionRepository.findByIdAndNegocioId(2L, 1L)).thenReturn(Optional.of(local));
        Usuario u = new Usuario();
        u.setNombre("Juan");
        when(usuarioRepository.findByUsername("admin1")).thenReturn(Optional.of(u));
        when(posventaRepository.save(any(Posventa.class))).thenAnswer(i -> i.getArgument(0));
    }

    @Test
    void laDevolucionVuelveAlStockYDevuelveElDinero() {
        PosventaResponse r = service.registrar(7L,
                new PosventaRequest(70L, TipoPosventa.DEVOLUCION, 2, null, "No le quedó"), "admin1");
        assertThat(r.montoDevuelto()).isEqualByComparingTo("500000");
        verify(inventarioRepository).sumar(1L, 10L, 2L, 2);
        verify(inventarioService, never()).restarStock(anyLong(), anyLong(), anyInt());
    }

    @Test
    void laGarantiaSacaUnParDeReemplazoSinDevolverDinero() {
        when(inventarioRepository.cantidadEn(10L, 2L)).thenReturn(Optional.of(3));
        PosventaResponse r = service.registrar(7L,
                new PosventaRequest(70L, TipoPosventa.GARANTIA, 1, null, "Se despegó la suela"), "admin1");
        assertThat(r.montoDevuelto()).isEqualByComparingTo("0");
        verify(inventarioService).restarStock(10L, 2L, 1);
        verify(inventarioRepository, never()).sumar(anyLong(), anyLong(), anyLong(), anyInt());
    }

    @Test
    void noSePuedeAtenderMasDeLoQueSeVendio() {
        when(posventaRepository.cantidadAtendida(70L)).thenReturn(1L);
        assertThatThrownBy(() -> service.registrar(7L,
                new PosventaRequest(70L, TipoPosventa.DEVOLUCION, 2, null, "x"), "admin1"))
                .hasMessage("Solo quedan 1 par(es) de ese producto por devolver o cambiar.");
        verify(posventaRepository, never()).save(any());
    }

    @Test
    void garantiaSinParesDeReemplazoYDatosInvalidosSeRechazan() {
        when(inventarioRepository.cantidadEn(10L, 2L)).thenReturn(Optional.of(0));
        assertThatThrownBy(() -> service.registrar(7L,
                new PosventaRequest(70L, TipoPosventa.GARANTIA, 1, null, "x"), "admin1"))
                .hasMessageStartingWith("No hay pares de reemplazo en Local");
        assertThatThrownBy(() -> service.registrar(7L,
                new PosventaRequest(70L, TipoPosventa.DEVOLUCION, 1, null, "  "), "admin1"))
                .hasMessage("Escribe el motivo.");
        assertThatThrownBy(() -> service.registrar(7L,
                new PosventaRequest(70L, null, 1, null, "x"), "admin1"))
                .hasMessage("Elige si es devolución o garantía.");
        verify(posventaRepository, never()).save(any());
    }
}
