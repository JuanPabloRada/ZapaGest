package com.zapgest.backend.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import com.zapgest.backend.dto.traslado.TrasladoRequest;
import com.zapgest.backend.dto.traslado.TrasladoResponse;
import com.zapgest.backend.exceptions.EstadoNoPermitidoException;
import com.zapgest.backend.exceptions.RecursoNoEncontradoException;
import com.zapgest.backend.models.Calidad;
import com.zapgest.backend.models.Color;
import com.zapgest.backend.models.EstadoTraslado;
import com.zapgest.backend.models.Referencia;
import com.zapgest.backend.models.Rol;
import com.zapgest.backend.models.Talla;
import com.zapgest.backend.models.Traslado;
import com.zapgest.backend.models.Ubicacion;
import com.zapgest.backend.models.Usuario;
import com.zapgest.backend.models.Variante;
import com.zapgest.backend.repositories.InventarioRepository;
import com.zapgest.backend.repositories.TrasladoRepository;
import com.zapgest.backend.repositories.UbicacionRepository;
import com.zapgest.backend.repositories.UsuarioRepository;
import com.zapgest.backend.repositories.VarianteRepository;

// Traslados: reglas de solicitar, despachar, recibir y cancelar. Todo simulado (sin base de datos).
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TrasladoServiceTest {

    @Mock
    private TrasladoRepository trasladoRepository;
    @Mock
    private UbicacionRepository ubicacionRepository;
    @Mock
    private VarianteRepository varianteRepository;
    @Mock
    private InventarioRepository inventarioRepository;
    @Mock
    private UsuarioRepository usuarioRepository;
    @Mock
    private InventarioService inventarioService;
    @Mock
    private MovimientoService movimientoService;
    @Mock
    private VarianteService varianteService;

    private TrasladoService service;
    private Ubicacion bodega;
    private Ubicacion local;
    private Variante variante;
    private Usuario admin;

    @BeforeEach
    void preparar() {
        service = new TrasladoService(trasladoRepository, ubicacionRepository, varianteRepository,
                inventarioRepository, usuarioRepository, inventarioService, movimientoService);
        service.setVarianteService(varianteService);

        bodega = ubicacion(8L, "Bodega 8", true);
        local = ubicacion(9L, "Local 9", true);

        Referencia ref = new Referencia();
        ref.setCodigo("AF1-001");
        ref.setNombre("Air Force");
        Color color = new Color();
        color.setNombre("Blanco");
        Talla talla = new Talla();
        talla.setValor(new BigDecimal("38.0"));
        Calidad calidad = new Calidad();
        calidad.setNombre("Original");

        variante = new Variante();
        variante.setId(101L);
        variante.setNegocioId(1L);
        variante.setReferencia(ref);
        variante.setColor(color);
        variante.setTalla(talla);
        variante.setCalidad(calidad);

        admin = new Usuario();
        admin.setId(3L);
        admin.setNombre("Juan");
        admin.setUsername("admin1");
        admin.setRol(Rol.DUENO); // el Dueno opera en todas; las reglas por ubicacion se prueban abajo

        when(ubicacionRepository.findByIdAndNegocioId(8L, 1L)).thenReturn(Optional.of(bodega));
        when(ubicacionRepository.findByIdAndNegocioId(9L, 1L)).thenReturn(Optional.of(local));
        when(varianteRepository.findById(101L)).thenReturn(Optional.of(variante));
        when(inventarioRepository.cantidadEn(101L, 8L)).thenReturn(Optional.of(24));
        when(usuarioRepository.findByUsername("admin1")).thenReturn(Optional.of(admin));
        when(trasladoRepository.save(any(Traslado.class))).thenAnswer(i -> {
            Traslado t = i.getArgument(0);
            if (t.getId() == null) {
                t.setId(1L);
            }
            return t;
        });
    }

    private static Ubicacion ubicacion(Long id, String nombre, boolean activa) {
        Ubicacion u = new Ubicacion();
        u.setId(id);
        u.setNegocioId(1L);
        u.setNombre(nombre);
        u.setActiva(activa);
        return u;
    }

    private Traslado traslado(EstadoTraslado estado) {
        Traslado t = new Traslado();
        t.setId(1L);
        t.setNegocioId(1L);
        t.setOrigen(bodega);
        t.setDestino(local);
        t.setVariante(variante);
        t.setCantidad(5);
        t.setEstado(estado);
        t.setSolicitadoPor(admin);
        t.setSolicitadoEn(java.time.Instant.now());
        when(trasladoRepository.buscarParaCambiar(1L, 1L)).thenReturn(Optional.of(t));
        return t;
    }

    // ---------- solicitar ----------

    @Test
    void solicitarCreaElTrasladoSinMoverStock() {
        TrasladoResponse r = service.solicitar(new TrasladoRequest(8L, 9L, 101L, 5), "admin1");

        assertThat(r.estado()).isEqualTo("SOLICITADO");
        assertThat(r.cantidad()).isEqualTo(5);
        assertThat(r.origen()).isEqualTo("Bodega 8");
        assertThat(r.destino()).isEqualTo("Local 9");
        assertThat(r.referencia()).isEqualTo("AF1-001");
        assertThat(r.talla()).isEqualTo("38");
        assertThat(r.solicitadoPor()).isEqualTo("Juan");
        assertThat(r.solicitadoEn()).isNotNull();
        assertThat(r.despachadoEn()).isNull();
        verifyNoInteractions(inventarioService, movimientoService);
    }

    @Test
    void origenYDestinoIgualesSeRechazan() {
        assertThatThrownBy(() -> service.solicitar(new TrasladoRequest(8L, 8L, 101L, 5), "admin1"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("El origen y el destino deben ser distintos.");
        verify(trasladoRepository, never()).save(any());
    }

    @Test
    void cantidadCeroOSuperiorAlTopeSeRechaza() {
        assertThatThrownBy(() -> service.solicitar(new TrasladoRequest(8L, 9L, 101L, 0), "admin1"))
                .hasMessage("La cantidad debe ser mayor que cero.");
        assertThatThrownBy(() -> service.solicitar(new TrasladoRequest(8L, 9L, 101L, 100_001), "admin1"))
                .hasMessage("La cantidad no puede superar 100000 pares por traslado.");
    }

    @Test
    void noSeSolicitaMasDeLoQueHayEnElOrigen() {
        assertThatThrownBy(() -> service.solicitar(new TrasladoRequest(8L, 9L, 101L, 25), "admin1"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("No hay suficientes pares en el origen: hay 24.");
        verify(trasladoRepository, never()).save(any());
    }

    @Test
    void unOrigenInactivoNoParticipa() {
        bodega.setActiva(false);
        assertThatThrownBy(() -> service.solicitar(new TrasladoRequest(8L, 9L, 101L, 5), "admin1"))
                .hasMessage("La ubicación de origen está inactiva.");
    }

    @Test
    void unDestinoInactivoNoParticipa() {
        local.setActiva(false);
        assertThatThrownBy(() -> service.solicitar(new TrasladoRequest(8L, 9L, 101L, 5), "admin1"))
                .hasMessage("La ubicación de destino está inactiva.");
    }

    @Test
    void unaVarianteQueNoExisteDa404() {
        when(varianteRepository.findById(999L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.solicitar(new TrasladoRequest(8L, 9L, 999L, 5), "admin1"))
                .isInstanceOf(RecursoNoEncontradoException.class);
    }

    // ---------- despachar ----------

    @Test
    void despacharSacaDelOrigenYDejaMovimientoNegativo() {
        traslado(EstadoTraslado.SOLICITADO);

        TrasladoResponse r = service.despachar(1L, "admin1");

        assertThat(r.estado()).isEqualTo("EN_MOVIMIENTO");
        assertThat(r.despachadoEn()).isNotNull();
        verify(inventarioService).restarStock(101L, 8L, 5);
        verify(movimientoService).registrarTraslado(variante, bodega, -5, admin);
        verify(inventarioService, never()).sumarStock(anyLong(), anyLong(), anyInt());
    }

    @Test
    void siYaNoAlcanzaAlDespacharNoCambiaElEstado() {
        Traslado t = traslado(EstadoTraslado.SOLICITADO);
        when(inventarioService.restarStock(101L, 8L, 5))
                .thenThrow(new IllegalArgumentException("No hay suficientes pares en el origen: hay 2."));

        assertThatThrownBy(() -> service.despachar(1L, "admin1"))
                .hasMessage("No hay suficientes pares en el origen: hay 2.");
        assertThat(t.getEstado()).isEqualTo(EstadoTraslado.SOLICITADO);
        verifyNoInteractions(movimientoService);
    }

    @Test
    void soloSeDespachaUnTrasladoSolicitado() {
        traslado(EstadoTraslado.EN_MOVIMIENTO);
        assertThatThrownBy(() -> service.despachar(1L, "admin1"))
                .isInstanceOf(EstadoNoPermitidoException.class)
                .hasMessage("Solo se puede despachar un traslado Solicitado.");
        verifyNoInteractions(inventarioService, movimientoService);
    }

    // ---------- recibir ----------

    @Test
    void recibirSumaEnElDestinoYDejaMovimientoPositivo() {
        traslado(EstadoTraslado.EN_MOVIMIENTO);

        TrasladoResponse r = service.recibir(1L, "admin1");

        assertThat(r.estado()).isEqualTo("LLEGO");
        assertThat(r.recibidoEn()).isNotNull();
        verify(inventarioService).sumarStock(101L, 9L, 5);
        verify(movimientoService).registrarTraslado(variante, local, 5, admin);
        verify(inventarioService, never()).restarStock(anyLong(), anyLong(), anyInt());
    }

    @Test
    void noSeRecibeUnTrasladoQueNoSeHaDespachado() {
        traslado(EstadoTraslado.SOLICITADO);
        assertThatThrownBy(() -> service.recibir(1L, "admin1"))
                .isInstanceOf(EstadoNoPermitidoException.class)
                .hasMessage("Solo se puede recibir un traslado En movimiento.");
    }

    @Test
    void unTrasladoQueYaLlegoNoSeRecibeDosVeces() {
        traslado(EstadoTraslado.LLEGO);
        assertThatThrownBy(() -> service.recibir(1L, "admin1"))
                .isInstanceOf(EstadoNoPermitidoException.class);
        verifyNoInteractions(inventarioService, movimientoService);
    }

    // ---------- cancelar ----------

    @Test
    void cancelarDesdeSolicitadoNoMueveStock() {
        traslado(EstadoTraslado.SOLICITADO);

        TrasladoResponse r = service.cancelar(1L, "admin1");

        assertThat(r.estado()).isEqualTo("CANCELADO");
        assertThat(r.canceladoEn()).isNotNull();
        verifyNoInteractions(inventarioService, movimientoService);
    }

    @Test
    void unTrasladoEnMovimientoYaNoSeCancela() {
        traslado(EstadoTraslado.EN_MOVIMIENTO);
        assertThatThrownBy(() -> service.cancelar(1L, "admin1"))
                .isInstanceOf(EstadoNoPermitidoException.class)
                .hasMessage("Solo se puede cancelar un traslado Solicitado.");
    }

    @Test
    void unTrasladoQueNoExisteDa404() {
        when(trasladoRepository.buscarParaCambiar(77L, 1L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.despachar(77L, "admin1"))
                .isInstanceOf(RecursoNoEncontradoException.class)
                .hasMessage("El traslado no existe.");
    }

    // ---------- rechazar (Sprint 3) ----------

    @Test
    void rechazarDevuelveLosParesAlOrigenYGuardaElMotivo() {
        traslado(EstadoTraslado.EN_MOVIMIENTO);

        TrasladoResponse r = service.rechazar(1L, "  Llegaron tallas 40 en vez de 38 ", "admin1");

        assertThat(r.estado()).isEqualTo("RECHAZADO");
        assertThat(r.motivoRechazo()).isEqualTo("Llegaron tallas 40 en vez de 38");
        assertThat(r.rechazadoEn()).isNotNull();
        verify(inventarioService).sumarStock(101L, 8L, 5);            // vuelve al ORIGEN (Bodega 8)
        verify(movimientoService).registrarTraslado(variante, bodega, 5, admin);
        verify(inventarioService, never()).sumarStock(101L, 9L, 5);   // nunca entra al destino
    }

    @Test
    void sinMotivoNoSeRechaza() {
        traslado(EstadoTraslado.EN_MOVIMIENTO);
        for (String motivo : new String[] { null, "", "   " }) {
            assertThatThrownBy(() -> service.rechazar(1L, motivo, "admin1"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Escribe el motivo del rechazo.");
        }
        assertThatThrownBy(() -> service.rechazar(1L, "x".repeat(256), "admin1"))
                .hasMessage("El motivo no puede superar 255 caracteres.");
        verifyNoInteractions(inventarioService, movimientoService);
    }

    @Test
    void soloSeRechazaUnTrasladoEnMovimiento() {
        for (EstadoTraslado estado : new EstadoTraslado[] { EstadoTraslado.SOLICITADO, EstadoTraslado.LLEGO,
                EstadoTraslado.CANCELADO, EstadoTraslado.RECHAZADO }) {
            traslado(estado);
            assertThatThrownBy(() -> service.rechazar(1L, "Mercancia equivocada", "admin1"))
                    .isInstanceOf(EstadoNoPermitidoException.class)
                    .hasMessage("Solo se puede rechazar un traslado En movimiento.");
        }
        verifyNoInteractions(inventarioService, movimientoService);
    }

    @Test
    void unTrasladoRechazadoYaNoSeRecibe() {
        traslado(EstadoTraslado.RECHAZADO);
        assertThatThrownBy(() -> service.recibir(1L, "admin1")).isInstanceOf(EstadoNoPermitidoException.class);
    }

    // ---------- listar ----------

    @Test
    void listarDevuelveLosTrasladosConSusNombres() {
        Traslado t = traslado(EstadoTraslado.SOLICITADO);
        when(trasladoRepository.listar(1L)).thenReturn(List.of(t));

        List<TrasladoResponse> lista = service.listar();

        assertThat(lista).hasSize(1);
        assertThat(lista.get(0).modelo()).isEqualTo("Air Force");
        assertThat(lista.get(0).color()).isEqualTo("Blanco");
        assertThat(lista.get(0).calidad()).isEqualTo("Original");
    }

    @Test
    void permisosPorUbicacion() {
        Usuario a = new Usuario();
        a.setRol(Rol.ADMIN);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> TrasladoService.verificarUbicacion(a, "solicitar", 8L, 9L))
                .isInstanceOf(com.zapgest.backend.exceptions.SinPermisoException.class);
        a.setUbicacionId(8L); // trabaja en la bodega (origen)
        TrasladoService.verificarUbicacion(a, "solicitar", 8L, 9L);
        TrasladoService.verificarUbicacion(a, "despachar", 8L, 9L);
        TrasladoService.verificarUbicacion(a, "cancelar", 8L, 9L);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> TrasladoService.verificarUbicacion(a, "recibir", 8L, 9L))
                .hasMessage("Solo puedes confirmar la llegada de traslados que llegan a tu ubicación.");
        // Doc 5.3: cualquier Administrador puede rechazar, desde cualquier ubicacion (aun sin ubicacion asignada)
        TrasladoService.verificarUbicacion(a, "rechazar", 8L, 9L);
        a.setUbicacionId(9L); // ahora en el destino
        TrasladoService.verificarUbicacion(a, "recibir", 8L, 9L);
        TrasladoService.verificarUbicacion(a, "rechazar", 8L, 9L);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> TrasladoService.verificarUbicacion(a, "despachar", 8L, 9L))
                .isInstanceOf(com.zapgest.backend.exceptions.SinPermisoException.class);
        a.setUbicacionId(5L); // ni origen ni destino
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> TrasladoService.verificarUbicacion(a, "solicitar", 8L, 9L))
                .isInstanceOf(com.zapgest.backend.exceptions.SinPermisoException.class);
    }

    // ---------- llegada con diferencia (doc 6.2) ----------

    private com.zapgest.backend.dto.traslado.RecepcionDiferenciaRequest dif(Integer cantidad, Long ref, String motivo) {
        return new com.zapgest.backend.dto.traslado.RecepcionDiferenciaRequest(cantidad, ref, ref == null ? null : 2L,
                ref == null ? null : 3L, ref == null ? null : 4L, motivo);
    }

    @Test
    void llegaronMasParesDeLosRegistrados() {
        Traslado t = traslado(EstadoTraslado.EN_MOVIMIENTO); // registrados 5
        when(inventarioRepository.cantidadEn(101L, 8L)).thenReturn(Optional.of(25)); // ya con los 5 devueltos

        TrasladoResponse r = service.recibirConDiferencia(1L, dif(7, null, "En la caja venian 7"), "admin1");

        assertThat(r.estado()).isEqualTo("LLEGO");
        assertThat(r.cantidad()).isEqualTo(5);            // lo registrado no se toca
        assertThat(r.cantidadRecibida()).isEqualTo(7);
        assertThat(r.motivoCorreccion()).isEqualTo("En la caja venian 7");
        verify(inventarioService).sumarStock(101L, 8L, 5);   // se deshace el despacho
        verify(inventarioService).restarStock(101L, 8L, 7);  // sale lo que de verdad llego
        verify(inventarioService).sumarStock(101L, 9L, 7);   // entra al destino
        assertThat(t.getVarianteRecibida()).isSameAs(variante);
    }

    @Test
    void llegoOtraReferencia() {
        traslado(EstadoTraslado.EN_MOVIMIENTO);
        Variante otra = new Variante();
        otra.setId(202L);
        otra.setReferencia(variante.getReferencia());
        otra.setColor(variante.getColor());
        otra.setTalla(variante.getTalla());
        otra.setCalidad(variante.getCalidad());
        when(varianteService.obtenerOCrear(1L, 2L, 3L, 4L)).thenReturn(otra);
        when(inventarioRepository.cantidadEn(202L, 8L)).thenReturn(Optional.of(5));

        TrasladoResponse r = service.recibirConDiferencia(1L, dif(5, 1L, "Mandaron color negro"), "admin1");

        assertThat(r.varianteRecibida()).isNotNull();
        verify(inventarioService).sumarStock(101L, 8L, 5);   // la registrada vuelve al origen
        verify(inventarioService).restarStock(202L, 8L, 5);  // sale la que llego
        verify(inventarioService).sumarStock(202L, 9L, 5);
    }

    @Test
    void llegadaConDiferenciaValidaDatosYStockDelOrigen() {
        traslado(EstadoTraslado.EN_MOVIMIENTO);
        when(inventarioRepository.cantidadEn(101L, 8L)).thenReturn(Optional.of(6));
        assertThatThrownBy(() -> service.recibirConDiferencia(1L, dif(5, null, "igual"), "admin1"))
                .hasMessage("Llegó lo mismo que se registró: usa Confirmar llegada.");
        assertThatThrownBy(() -> service.recibirConDiferencia(1L, dif(7, null, " "), "admin1"))
                .hasMessage("Escribe el motivo de la corrección.");
        assertThatThrownBy(() -> service.recibirConDiferencia(1L, dif(0, null, "x"), "admin1"))
                .hasMessage("Escribe cuántos pares llegaron (al menos 1).");
        assertThatThrownBy(() -> service.recibirConDiferencia(1L, dif(9, null, "Llegaron 9"), "admin1"))
                .hasMessageStartingWith("En Bodega 8 el sistema solo tiene 6 par(es)");
        verify(inventarioService, never()).sumarStock(101L, 9L, 9);
    }

    @Test
    void soloSeCorrigeUnTrasladoEnMovimiento() {
        traslado(EstadoTraslado.SOLICITADO);
        assertThatThrownBy(() -> service.recibirConDiferencia(1L, dif(7, null, "Llegaron 7"), "admin1"))
                .isInstanceOf(com.zapgest.backend.exceptions.EstadoNoPermitidoException.class);
    }
}
