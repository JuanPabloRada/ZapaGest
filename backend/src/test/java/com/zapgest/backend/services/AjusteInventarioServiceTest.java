package com.zapgest.backend.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import com.zapgest.backend.dto.inventario.AjusteRequest;
import com.zapgest.backend.dto.inventario.AjusteResponse;
import com.zapgest.backend.dto.inventario.ReclasificacionRequest;
import com.zapgest.backend.models.AjusteInventario;
import com.zapgest.backend.models.Calidad;
import com.zapgest.backend.models.Color;
import com.zapgest.backend.models.Referencia;
import com.zapgest.backend.models.Talla;
import com.zapgest.backend.models.Ubicacion;
import com.zapgest.backend.models.Usuario;
import com.zapgest.backend.models.Variante;
import com.zapgest.backend.repositories.AjusteInventarioRepository;
import com.zapgest.backend.repositories.InventarioRepository;
import com.zapgest.backend.repositories.UbicacionRepository;
import com.zapgest.backend.repositories.UsuarioRepository;
import com.zapgest.backend.repositories.VarianteRepository;

// Correccion de inventario (doc 6.1): cantidades y referencia/color/talla/calidad, siempre con motivo y trazabilidad
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AjusteInventarioServiceTest {

    @Mock private AjusteInventarioRepository ajusteRepository;
    @Mock private InventarioRepository inventarioRepository;
    @Mock private VarianteRepository varianteRepository;
    @Mock private UbicacionRepository ubicacionRepository;
    @Mock private UsuarioRepository usuarioRepository;
    @Mock private MovimientoService movimientoService;
    @Mock private VarianteService varianteService;

    private AjusteInventarioService service;
    private Variante blanco;
    private Variante negro;
    private Ubicacion local;
    private Usuario juan;

    private static Variante variante(Long id, String color) {
        Referencia ref = new Referencia();
        ref.setId(1L);
        ref.setMarca("Nike");
        ref.setNombre("Air Force");
        ref.setCodigo("AF1");
        Color c = new Color();
        c.setNombre(color);
        Talla t = new Talla();
        t.setValor(new BigDecimal("38.0"));
        Calidad q = new Calidad();
        q.setNombre("Original");
        Variante v = new Variante();
        v.setId(id);
        v.setNegocioId(1L);
        v.setReferencia(ref);
        v.setColor(c);
        v.setTalla(t);
        v.setCalidad(q);
        return v;
    }

    @BeforeEach
    void preparar() {
        service = new AjusteInventarioService(ajusteRepository, inventarioRepository, varianteRepository,
                ubicacionRepository, usuarioRepository, movimientoService);
        service.setVarianteService(varianteService);
        blanco = variante(10L, "Blanco");
        negro = variante(11L, "Negro");
        local = new Ubicacion();
        local.setId(2L);
        local.setNombre("Local");
        local.setActiva(true);
        juan = new Usuario();
        juan.setNombre("Juan");
        when(varianteRepository.findById(10L)).thenReturn(Optional.of(blanco));
        when(ubicacionRepository.findByIdAndNegocioId(2L, 1L)).thenReturn(Optional.of(local));
        when(usuarioRepository.findByUsername("admin1")).thenReturn(Optional.of(juan));
        when(ajusteRepository.save(any(AjusteInventario.class))).thenAnswer(i -> i.getArgument(0));
        when(inventarioRepository.cantidadParaCorregir(10L, 2L)).thenReturn(Optional.of(100));
    }

    // ---------- cantidad ----------

    @Test
    void corregirCantidadGuardaAntesDespuesMotivoYDejaMovimiento() {
        AjusteResponse r = service.corregir(new AjusteRequest(10L, 2L, 10, " Se digito 100 en vez de 10 "), "admin1");
        assertThat(r.cantidadAnterior()).isEqualTo(100);
        assertThat(r.cantidadNueva()).isEqualTo(10);
        assertThat(r.diferencia()).isEqualTo(-90);
        assertThat(r.motivo()).isEqualTo("Se digito 100 en vez de 10");
        assertThat(r.usuario()).isEqualTo("Juan");
        assertThat(r.tipo()).isEqualTo("CANTIDAD");
        verify(inventarioRepository).fijarCantidad(10L, 2L, 10);
        verify(movimientoService).registrarSalida(blanco, local, 90, juan);
    }

    @Test
    void corregirCantidadHaciaArribaDejaEntrada() {
        service.corregir(new AjusteRequest(10L, 2L, 120, "Faltaba una caja"), "admin1");
        verify(movimientoService).registrarEntrada(blanco, local, 20, juan);
    }

    @Test
    void corregirCantidadValidaLosDatos() {
        assertThatThrownBy(() -> service.corregir(new AjusteRequest(10L, 2L, 100, "igual"), "admin1"))
                .hasMessageContaining("no hay nada que corregir");
        assertThatThrownBy(() -> service.corregir(new AjusteRequest(10L, 2L, 5, " "), "admin1"))
                .hasMessage("Escribe el motivo de la corrección.");
        assertThatThrownBy(() -> service.corregir(new AjusteRequest(10L, 2L, -1, "x"), "admin1"))
                .hasMessage("La cantidad correcta debe ser cero o más.");
        verify(ajusteRepository, never()).save(any());
    }

    // ---------- referencia / color / talla / calidad ----------

    @Test
    void reclasificarPasaLosParesAlProductoCorrecto() {
        when(varianteService.obtenerOCrear(1L, 2L, 3L, 4L)).thenReturn(negro);
        ArgumentCaptor<AjusteInventario> guardado = ArgumentCaptor.forClass(AjusteInventario.class);

        AjusteResponse r = service.reclasificar(
                new ReclasificacionRequest(10L, 2L, 30, 1L, 2L, 3L, 4L, "Eran negros, se registraron blancos"), "admin1");

        verify(inventarioRepository).fijarCantidad(10L, 2L, 70);          // salen 30 del blanco
        verify(inventarioRepository).sumar(1L, 11L, 2L, 30);               // entran 30 al negro
        verify(movimientoService).registrarSalida(blanco, local, 30, juan);
        verify(movimientoService).registrarEntrada(negro, local, 30, juan);
        verify(ajusteRepository).save(guardado.capture());
        assertThat(guardado.getValue().getVarianteDestino()).isSameAs(negro);
        assertThat(r.tipo()).isEqualTo("RECLASIFICACION");
        assertThat(r.destino()).contains("Negro");
        assertThat(r.cantidadAnterior()).isEqualTo(100);
        assertThat(r.cantidadNueva()).isEqualTo(70);
    }

    @Test
    void reclasificarValidaMismoProductoStockYMotivo() {
        when(varianteService.obtenerOCrear(1L, 2L, 3L, 4L)).thenReturn(blanco);
        assertThatThrownBy(() -> service.reclasificar(new ReclasificacionRequest(10L, 2L, 5, 1L, 2L, 3L, 4L, "x"), "admin1"))
                .hasMessageContaining("es el mismo");
        when(varianteService.obtenerOCrear(1L, 2L, 3L, 4L)).thenReturn(negro);
        assertThatThrownBy(() -> service.reclasificar(new ReclasificacionRequest(10L, 2L, 101, 1L, 2L, 3L, 4L, "x"), "admin1"))
                .hasMessageStartingWith("En Local solo hay 100 par(es)");
        assertThatThrownBy(() -> service.reclasificar(new ReclasificacionRequest(10L, 2L, 5, 1L, null, 3L, 4L, "x"), "admin1"))
                .hasMessage("Elige la referencia, el color, la talla y la calidad correctos.");
        assertThatThrownBy(() -> service.reclasificar(new ReclasificacionRequest(10L, 2L, 5, 1L, 2L, 3L, 4L, ""), "admin1"))
                .hasMessage("Escribe el motivo de la corrección.");
        verify(inventarioRepository, never()).sumar(anyLong(), anyLong(), anyLong(), anyInt());
        verify(ajusteRepository, never()).save(any());
    }
}
