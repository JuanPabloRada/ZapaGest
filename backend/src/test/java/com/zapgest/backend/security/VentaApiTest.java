package com.zapgest.backend.security;

import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import com.zapgest.backend.config.SeguridadConfig;
import com.zapgest.backend.controllers.VentaController;
import com.zapgest.backend.dto.venta.LineaVentaRequest;
import com.zapgest.backend.dto.venta.LineaVentaResponse;
import com.zapgest.backend.dto.venta.VentaRequest;
import com.zapgest.backend.dto.venta.VentaResponse;
import com.zapgest.backend.exceptions.CatalogoErrores;
import com.zapgest.backend.exceptions.ManejadorErrores;
import com.zapgest.backend.models.Rol;
import com.zapgest.backend.models.Usuario;
import com.zapgest.backend.repositories.UsuarioRepository;
import com.zapgest.backend.services.VentaService;

import jakarta.servlet.Filter;

// HU-16: seguridad real (JWT y roles) y formato de la venta. El servicio es simulado.
@ExtendWith(SpringExtension.class)
@WebAppConfiguration
@org.springframework.test.context.ContextConfiguration(classes = VentaApiTest.Contexto.class)
@TestPropertySource(properties = {
        "app.jwt.secret=" + PermisosApiTest.CLAVE_PRUEBA,
        "app.cors.allowed-origins=http://localhost:5500"
})
class VentaApiTest {

    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    @Import({ SeguridadConfig.class, JwtService.class, JwtAuthenticationFilter.class,
            RestAuthenticationEntryPoint.class, RestAccessDeniedHandler.class, ManejadorErrores.class,
            CatalogoErrores.class, com.zapgest.backend.exceptions.VentaErrores.class, VentaController.class })
    static class Contexto {
    }

    @Autowired
    private WebApplicationContext contexto;
    @Autowired
    private JwtService jwtService;
    @Autowired
    @org.springframework.beans.factory.annotation.Qualifier("springSecurityFilterChain")
    private Filter cadenaSeguridad;

    @MockitoBean
    private UsuarioRepository usuarioRepository;
    @MockitoBean
    private VentaService ventaService;
    @MockitoBean
    private com.zapgest.backend.services.PosventaService posventaService;

    private MockMvc mvc;

    private static final String CUERPO =
            "{\"lineas\":[{\"varianteId\":10,\"ubicacionId\":1,\"cantidad\":2,\"precioUnitario\":250000}]}";

    private static VentaResponse respuesta() {
        return new VentaResponse(77L, Instant.parse("2026-12-06T15:00:00Z"), new BigDecimal("500000.00"), 2,
                List.of(new LineaVentaResponse(10L, "Nike", "Air Force 1", "001", "Blanco", "37", "AAA", 1L,
                        "Apartamento", 2, new BigDecimal("250000.00"), new BigDecimal("500000.00"), 1L)), "EFECTIVO");
    }

    @BeforeEach
    void preparar() {
        reset(usuarioRepository, ventaService);
        mvc = MockMvcBuilders.webAppContextSetup(contexto).addFilters(cadenaSeguridad).build();
        when(ventaService.registrar(any(), anyString())).thenReturn(respuesta());
        when(ventaService.listar()).thenReturn(List.of(respuesta()));
        when(ventaService.historial(any(), any(), any(), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt()))
                .thenReturn(new org.springframework.data.domain.PageImpl<>(List.of(respuesta())));
        when(ventaService.disponibles()).thenReturn(List.of());
    }

    private String bearer(String username, Rol rol) {
        Usuario u = new Usuario();
        u.setId(1L);
        u.setNegocioId(1L);
        u.setNombre(username);
        u.setUsername(username);
        u.setRol(rol);
        u.setActivo(true);
        when(usuarioRepository.findByUsername(username)).thenReturn(Optional.of(u));
        return "Bearer " + jwtService.emitir(u);
    }

    @Test
    void sinTokenDa401() throws Exception {
        mvc.perform(post("/api/ventas").contentType(MediaType.APPLICATION_JSON).content(CUERPO))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/ventas")).andExpect(status().isUnauthorized());
    }

    @Test
    void losTresRolesPuedenRegistrarUnaVenta() throws Exception {
        for (Rol rol : Rol.values()) {
            mvc.perform(post("/api/ventas").header("Authorization", bearer("u_" + rol, rol))
                    .contentType(MediaType.APPLICATION_JSON).content(CUERPO))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.id").value(77))
                    .andExpect(jsonPath("$.total").value(500000.00))
                    .andExpect(jsonPath("$.lineas[0].marca").value("Nike"));
        }
    }

    @Test
    void elCuerpoLlegaAlServicioConQuienLaRegistra() throws Exception {
        mvc.perform(post("/api/ventas").header("Authorization", bearer("vend1", Rol.VENDEDOR))
                .contentType(MediaType.APPLICATION_JSON).content(CUERPO))
                .andExpect(status().isCreated());

        verify(ventaService).registrar(eq(new VentaRequest(List.of(
                new LineaVentaRequest(10L, 1L, 2, new BigDecimal("250000"))))), eq("vend1"));
    }

    @Test
    void soloDuenoYAdminVenLaListaDeVentas() throws Exception {
        mvc.perform(get("/api/ventas").header("Authorization", bearer("vend", Rol.VENDEDOR)))
                .andExpect(status().isForbidden());
        for (Rol rol : List.of(Rol.DUENO, Rol.ADMIN)) {
            mvc.perform(get("/api/ventas").header("Authorization", bearer("u_" + rol, rol)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$[0].pares").value(2));
        }
    }

    @Test
    void laRespuestaNoTraeCostosNiVendedor() throws Exception {
        mvc.perform(post("/api/ventas").header("Authorization", bearer("dueno", Rol.DUENO))
                .contentType(MediaType.APPLICATION_JSON).content(CUERPO))
                .andExpect(jsonPath("$", not(hasKey("vendedor"))))
                .andExpect(jsonPath("$.lineas[0]", not(hasKey("costoAdquisicion"))))
                .andExpect(jsonPath("$.lineas[0]", not(hasKey("precioMinimo"))));
    }

    @Test
    void unaReglaQueFallaDa400ConMensaje() throws Exception {
        when(ventaService.registrar(any(), anyString()))
                .thenThrow(new IllegalArgumentException("El precio no puede ser menor que el mínimo (200000)."));
        mvc.perform(post("/api/ventas").header("Authorization", bearer("dueno", Rol.DUENO))
                .contentType(MediaType.APPLICATION_JSON).content(CUERPO))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.mensaje").value("El precio no puede ser menor que el mínimo (200000)."));
    }

    @Test
    void unaCantidadConDecimalesSeRechaza() throws Exception {
        // Observacion del profesor: "10.00" no puede terminar siendo otra cantidad
        mvc.perform(post("/api/ventas").header("Authorization", bearer("dueno", Rol.DUENO))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"lineas\":[{\"varianteId\":10,\"ubicacionId\":1,\"cantidad\":10.5}]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.mensaje").exists());
        mvc.perform(post("/api/ventas").header("Authorization", bearer("dueno", Rol.DUENO))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"lineas\":[{\"varianteId\":10,\"ubicacionId\":1,\"cantidad\":\"10.5\"}]}"))
                .andExpect(status().isBadRequest());
        verify(ventaService, never()).registrar(any(), anyString());
    }

    @Test
    void elVendedorVeDisponiblesPeroNoHistorialNiCierre() throws Exception {
        String t = bearer("vend", Rol.VENDEDOR);
        mvc.perform(get("/api/ventas/disponibles").header("Authorization", t)).andExpect(status().isOk());
        mvc.perform(get("/api/ventas/cierre").header("Authorization", t)).andExpect(status().isForbidden());
        mvc.perform(get("/api/ventas/5").header("Authorization", t)).andExpect(status().isForbidden());
        mvc.perform(get("/api/ventas").header("Authorization", bearer("dueno", Rol.DUENO)))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.header().string("X-Total-Count", "1"));
    }

    @Test
    void ventaQueChocaConOtraDa409() throws Exception {
        when(ventaService.registrar(any(), anyString()))
                .thenThrow(new com.zapgest.backend.exceptions.ConflictoStockException("Otra venta se llevó los pares."));
        mvc.perform(post("/api/ventas").header("Authorization", bearer("vend", Rol.VENDEDOR))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"lineas\":[{\"varianteId\":10,\"ubicacionId\":1,\"cantidad\":1}]}"))
                .andExpect(status().isConflict());
    }

    // ---------- auditoria, hallazgo 3: Admin limitado a su ubicacion ----------

    private String bearerAdminEn(String username, Long ubicacionId) {
        String token = bearer(username, Rol.ADMIN);
        usuarioRepository.findByUsername(username).orElseThrow().setUbicacionId(ubicacionId);
        return token;
    }

    @Test
    void elAdminConUbicacionSoloVeElHistorialYElCierreDeLaSuya() throws Exception {
        String t = bearerAdminEn("adminLocal", 2L);
        mvc.perform(get("/api/ventas").param("ubicacionId", "1").header("Authorization", t)).andExpect(status().isOk());
        verify(ventaService).historial(any(), any(), eq(2L), org.mockito.ArgumentMatchers.anyInt(), org.mockito.ArgumentMatchers.anyInt());
        mvc.perform(get("/api/ventas/cierre").param("ubicacionId", "1").header("Authorization", t)).andExpect(status().isOk());
        verify(ventaService).cierre(any(), eq(2L));
    }

    @Test
    void elDuenoPuedeElegirCualquierUbicacion() throws Exception {
        mvc.perform(get("/api/ventas/cierre").param("ubicacionId", "1").header("Authorization", bearer("dueno", Rol.DUENO)))
                .andExpect(status().isOk());
        verify(ventaService).cierre(any(), eq(1L));
    }

    @Test
    void elAdminNoVeElDetalleDeUnaVentaDeOtraUbicacion() throws Exception {
        when(ventaService.detalle(77L)).thenReturn(respuesta()); // la venta 77 saco pares de la ubicacion 1
        mvc.perform(get("/api/ventas/77").header("Authorization", bearerAdminEn("adminLocal", 2L)))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/ventas/77").header("Authorization", bearerAdminEn("adminApto", 1L)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value(77));
    }
}
