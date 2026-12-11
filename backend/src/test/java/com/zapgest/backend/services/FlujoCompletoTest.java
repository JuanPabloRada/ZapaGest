package com.zapgest.backend.services;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import com.zapgest.backend.dto.inventario.AjusteRequest;
import com.zapgest.backend.dto.inventario.IngresoRequest;
import com.zapgest.backend.dto.inventario.ReclasificacionRequest;
import com.zapgest.backend.dto.traslado.RecepcionDiferenciaRequest;
import com.zapgest.backend.dto.traslado.TrasladoRequest;
import com.zapgest.backend.dto.traslado.TrasladoResponse;
import com.zapgest.backend.dto.venta.LineaVentaRequest;
import com.zapgest.backend.dto.venta.VentaRequest;
import com.zapgest.backend.models.Calidad;
import com.zapgest.backend.models.Color;
import com.zapgest.backend.models.Referencia;
import com.zapgest.backend.models.ReferenciaCalidad;
import com.zapgest.backend.models.Rol;
import com.zapgest.backend.models.Talla;
import com.zapgest.backend.models.Ubicacion;
import com.zapgest.backend.models.Usuario;
import com.zapgest.backend.repositories.CalidadRepository;
import com.zapgest.backend.repositories.ColorRepository;
import com.zapgest.backend.repositories.InventarioRepository;
import com.zapgest.backend.repositories.ReferenciaRepository;
import com.zapgest.backend.repositories.TallaRepository;
import com.zapgest.backend.repositories.UbicacionRepository;
import com.zapgest.backend.repositories.UsuarioRepository;

// Doc Sprint Final 5.7: prueba de FLUJO COMPLETO contra PostgreSQL real, de punta a punta y con los servicios de verdad:
// ingreso -> traslado rechazado (los pares vuelven) -> traslado que llega distinto -> venta -> venta sin stock ->
// venta bajo el minimo -> correccion de cantidad -> correccion de color -> revisa stock, movimientos y auditoria.
// Todo corre en UNA transaccion que se deshace al final: no deja datos en la base. Solo corre si JWT_SECRET existe.
@SpringBootTest
@Transactional
@EnabledIfEnvironmentVariable(named = "JWT_SECRET", matches = ".+")
class FlujoCompletoTest {

    @Autowired private IngresoMercanciaService ingresoService;
    @Autowired private TrasladoService trasladoService;
    @Autowired private VentaService ventaService;
    @Autowired private AjusteInventarioService ajusteService;
    @Autowired private VarianteService varianteService;
    @Autowired private InventarioRepository inventarioRepository;
    @Autowired private UbicacionRepository ubicacionRepository;
    @Autowired private UsuarioRepository usuarioRepository;
    @Autowired private ReferenciaRepository referenciaRepository;
    @Autowired private ColorRepository colorRepository;
    @Autowired private CalidadRepository calidadRepository;
    @Autowired private TallaRepository tallaRepository;
    @Autowired private JdbcTemplate jdbc;

    private String dueno;
    private Ubicacion bodega;
    private Ubicacion local;
    private Referencia referencia;
    private Color blanco;
    private Color negro;
    private Talla talla;
    private Calidad calidad;

    @BeforeEach
    void preparar() {
        String s = String.valueOf(System.nanoTime());
        s = s.substring(s.length() - 7);

        Usuario u = new Usuario();
        u.setNegocioId(1L);
        u.setNombre("Dueño flujo");
        u.setUsername("zz-flujo-" + s);
        u.setPasswordHash("no-se-usa");
        u.setRol(Rol.DUENO);
        u.setActivo(true);
        dueno = usuarioRepository.save(u).getUsername();

        bodega = ubicacion("zz-bodega-" + s);
        local = ubicacion("zz-local-" + s);

        blanco = color("zz-blanco-" + s);
        negro = color("zz-negro-" + s);
        calidad = new Calidad();
        calidad.setNegocioId(1L);
        calidad.setNombre("zz-cal-" + s);
        calidad = calidadRepository.save(calidad);
        talla = tallaRepository.findAll().get(0); // las siembra SembradoTallas al arrancar

        referencia = new Referencia();
        referencia.setNegocioId(1L);
        referencia.setCodigo("zz-" + s);
        referencia.setNombre("Flujo completo");
        referencia.setMarca("Prueba");
        referencia.getColores().add(blanco);
        referencia.getColores().add(negro);
        referencia.getTallas().add(talla);
        ReferenciaCalidad precios = new ReferenciaCalidad();
        precios.setReferencia(referencia);
        precios.setCalidad(calidad);
        precios.setCostoAdquisicion(new BigDecimal("100000"));
        precios.setPrecioMinimo(new BigDecimal("200000"));
        precios.setPrecioSugerido(new BigDecimal("250000"));
        referencia.getPrecios().add(precios);
        referencia = referenciaRepository.save(referencia);
    }

    private Ubicacion ubicacion(String nombre) {
        Ubicacion u = new Ubicacion();
        u.setNegocioId(1L);
        u.setNombre(nombre);
        u.setActiva(true);
        return ubicacionRepository.save(u);
    }

    private Color color(String nombre) {
        Color c = new Color();
        c.setNegocioId(1L);
        c.setNombre(nombre);
        return colorRepository.save(c);
    }

    private int stock(Long varianteId, Ubicacion u) {
        return inventarioRepository.cantidadEn(varianteId, u.getId()).orElse(0);
    }

    @Test
    void flujoCompletoDeUnDiaDeTrabajo() {
        // 1) Ingreso de 20 pares blancos a la bodega
        Long blancoId = ingresoService.ingresar(new IngresoRequest(bodega.getId(), referencia.getId(), blanco.getId(),
                talla.getId(), calidad.getId(), 20), dueno).varianteId();
        assertThat(stock(blancoId, bodega)).isEqualTo(20);

        // 2) Traslado de 5 que se rechaza al llegar: los 5 vuelven a la bodega
        Long t1 = trasladoService.solicitar(new TrasladoRequest(bodega.getId(), local.getId(), blancoId, 5), dueno).id();
        trasladoService.despachar(t1, dueno);
        assertThat(stock(blancoId, bodega)).isEqualTo(15);
        TrasladoResponse rechazado = trasladoService.rechazar(t1, "Cajas mojadas", dueno);
        assertThat(rechazado.estado()).isEqualTo("RECHAZADO");
        assertThat(stock(blancoId, bodega)).isEqualTo(20);
        assertThat(stock(blancoId, local)).isZero();

        // 3) Traslado de 5 donde en la caja venian 6: lo que llego es lo que salio
        Long t2 = trasladoService.solicitar(new TrasladoRequest(bodega.getId(), local.getId(), blancoId, 5), dueno).id();
        trasladoService.despachar(t2, dueno);
        TrasladoResponse distinto = trasladoService.recibirConDiferencia(t2,
                new RecepcionDiferenciaRequest(6, null, null, null, null, "En la caja venian 6"), dueno);
        assertThat(distinto.cantidad()).isEqualTo(5);           // lo registrado se conserva
        assertThat(distinto.cantidadRecibida()).isEqualTo(6);
        assertThat(stock(blancoId, bodega)).isEqualTo(14);
        assertThat(stock(blancoId, local)).isEqualTo(6);

        // 4) Venta de 2 en el local (precio sugerido, efectivo)
        ventaService.registrar(new VentaRequest(List.of(new LineaVentaRequest(blancoId, local.getId(), 2, null)), "EFECTIVO"), dueno);
        assertThat(stock(blancoId, local)).isEqualTo(4);

        // 5) Venta sin stock suficiente y venta bajo el minimo: no tocan nada
        assertThatThrownBy(() -> ventaService.registrar(
                new VentaRequest(List.of(new LineaVentaRequest(blancoId, local.getId(), 10, null)), "EFECTIVO"), dueno))
                .hasMessageStartingWith("No hay suficientes pares");
        assertThatThrownBy(() -> ventaService.registrar(
                new VentaRequest(List.of(new LineaVentaRequest(blancoId, local.getId(), 1, new BigDecimal("150000"))), "TARJETA"), dueno))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(stock(blancoId, local)).isEqualTo(4);

        // 6) Correccion de cantidad: en el local hay 3, no 4
        ajusteService.corregir(new AjusteRequest(blancoId, local.getId(), 3, "Conteo fisico: hay 3"), dueno);
        assertThat(stock(blancoId, local)).isEqualTo(3);

        // 7) Correccion de color: 1 de esos 3 es negro
        Long negroId = varianteService.obtenerOCrear(referencia.getId(), negro.getId(), talla.getId(), calidad.getId()).getId();
        ajusteService.reclasificar(new ReclasificacionRequest(blancoId, local.getId(), 1, referencia.getId(), negro.getId(),
                talla.getId(), calidad.getId(), "Uno era negro"), dueno);
        assertThat(stock(blancoId, local)).isEqualTo(2);
        assertThat(stock(negroId, local)).isEqualTo(1);

        // 8) Trazabilidad: cada paso dejo movimiento y las correcciones su auditoria con motivo y usuario
        Integer movimientos = jdbc.queryForObject(
                "select count(*) from movimiento where variante_id in (?, ?)", Integer.class, blancoId, negroId);
        // ingreso, despacho t1, rechazo t1, despacho t2, deshacer t2, salida real t2, llegada t2, venta,
        // ajuste cantidad, reclasificacion (salida + entrada) = 11
        assertThat(movimientos).isEqualTo(11);
        assertThat(ajusteService.listar()).filteredOn(a -> a.ubicacionId().equals(local.getId()))
                .extracting(a -> a.tipo() + ":" + a.motivo())
                .containsExactly("RECLASIFICACION:Uno era negro", "CANTIDAD:Conteo fisico: hay 3");
    }
}
