package com.zapgest.backend.controllers;

import java.security.Principal;
import java.time.LocalDate;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.zapgest.backend.dto.venta.CierreCajaResponse;
import com.zapgest.backend.dto.venta.DisponibleVentaResponse;
import com.zapgest.backend.dto.venta.VentaRequest;
import com.zapgest.backend.dto.venta.VentaResponse;
import com.zapgest.backend.services.VentaService;

// HU-16 y Sprint 3 (propuestas A y B). Permisos en SeguridadConfig:
//   POST /api/ventas y GET /api/ventas/disponibles -> Dueno, Admin y Vendedor
//   GET  /api/ventas, /api/ventas/{id} y /api/ventas/cierre -> Dueno y Admin
@RestController
@RequestMapping("/api/ventas")
public class VentaController {

    private final VentaService service;

    private final com.zapgest.backend.services.PosventaService posventaService;
    private final com.zapgest.backend.repositories.UsuarioRepository usuarioRepository;

    public VentaController(VentaService service, com.zapgest.backend.services.PosventaService posventaService,
            com.zapgest.backend.repositories.UsuarioRepository usuarioRepository) {
        this.posventaService = posventaService;
        this.service = service;
        this.usuarioRepository = usuarioRepository;
    }

    // Auditoria (hallazgo 3): un Administrador CON ubicacion solo consulta ventas de su ubicacion, aunque pida otra.
    // Dueno (y un Admin sin ubicacion asignada): null = sin limite.
    private Long ubicacionForzada(Principal principal) {
        return usuarioRepository.findByUsername(principal.getName())
                .filter(u -> u.getRol() == com.zapgest.backend.models.Rol.ADMIN && u.getUbicacionId() != null)
                .map(com.zapgest.backend.models.Usuario::getUbicacionId)
                .orElse(null);
    }

    // Un Admin limitado solo ve una venta si saco pares de su ubicacion; si no, 404 (no revela que existe)
    private VentaResponse ventaVisible(Long id, Principal principal) {
        VentaResponse venta = service.detalle(id);
        Long mia = ubicacionForzada(principal);
        if (mia != null && venta.lineas().stream().noneMatch(l -> mia.equals(l.ubicacionId()))) {
            throw new com.zapgest.backend.exceptions.RecursoNoEncontradoException("No se encontró la venta.");
        }
        return venta;
    }

    @PostMapping
    public ResponseEntity<VentaResponse> registrar(@RequestBody VentaRequest datos, Principal principal) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.registrar(datos, principal.getName()));
    }

    @GetMapping("/disponibles")
    public List<DisponibleVentaResponse> disponibles() {
        return service.disponibles();
    }

    // GET /api/ventas?desde=2026-12-01&hasta=2026-12-09&ubicacionId=2&pagina=0&tamano=20
    // El total de ventas que cumplen el filtro va en el header X-Total-Count.
    @GetMapping
    public ResponseEntity<List<VentaResponse>> historial(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
            @RequestParam(required = false) Long ubicacionId,
            @RequestParam(defaultValue = "0") int pagina,
            @RequestParam(defaultValue = "20") int tamano,
            Principal principal) {
        Long mia = ubicacionForzada(principal);
        Page<VentaResponse> resultado = service.historial(desde, hasta, mia != null ? mia : ubicacionId, pagina, tamano);
        return ResponseEntity.ok()
                .header(ConsultaInventarioController.HEADER_TOTAL, String.valueOf(resultado.getTotalElements()))
                .body(resultado.getContent());
    }

    @GetMapping("/cierre")
    public CierreCajaResponse cierre(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fecha,
            @RequestParam(required = false) Long ubicacionId,
            Principal principal) {
        Long mia = ubicacionForzada(principal);
        return service.cierre(fecha, mia != null ? mia : ubicacionId);
    }

    // Devoluciones y garantias de una venta (solo Dueno y Administrador)
    @org.springframework.web.bind.annotation.PostMapping("/{id}/posventa")
    public ResponseEntity<com.zapgest.backend.dto.venta.PosventaResponse> posventa(@PathVariable Long id,
            @RequestBody com.zapgest.backend.dto.venta.PosventaRequest datos, Principal principal) {
        ventaVisible(id, principal);
        return ResponseEntity.status(org.springframework.http.HttpStatus.CREATED)
                .body(posventaService.registrar(id, datos, principal.getName()));
    }

    @GetMapping("/{id}/posventa")
    public List<com.zapgest.backend.dto.venta.PosventaResponse> posventaDeLaVenta(@PathVariable Long id,
            Principal principal) {
        ventaVisible(id, principal);
        return posventaService.deLaVenta(id);
    }

    @GetMapping("/{id}")
    public VentaResponse detalle(@PathVariable Long id, Principal principal) {
        return ventaVisible(id, principal);
    }
}
