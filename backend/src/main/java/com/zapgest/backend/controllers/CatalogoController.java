package com.zapgest.backend.controllers;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.zapgest.backend.dto.catalogo.CatalogoRequest;
import com.zapgest.backend.dto.catalogo.CatalogoResponse;
import com.zapgest.backend.dto.catalogo.OpcionesReferenciaResponse;
import com.zapgest.backend.services.CatalogoService;

// HU-05: GET, POST y PUT /api/catalogo (requieren token; ver SeguridadConfig)
@RestController
@RequestMapping("/api/catalogo")
public class CatalogoController {

    private final CatalogoService service;

    public CatalogoController(CatalogoService service) {
        this.service = service;
    }

    @GetMapping
    public List<CatalogoResponse> listar(Authentication auth) {
        return service.listar().stream().map(r -> segunRol(r, auth)).toList();
    }

    // HU-07: colores, tallas y calidades de una referencia (sin costos). DUENO o ADMIN
    @GetMapping("/{id}/opciones")
    public OpcionesReferenciaResponse opciones(@PathVariable Long id) {
        return service.opciones(id);
    }

    @PostMapping
    public ResponseEntity<CatalogoResponse> crear(@RequestBody CatalogoRequest datos, Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED).body(segunRol(service.crear(datos), auth));
    }

    // Editar una referencia: mismo cuerpo que el POST (DUENO o ADMIN)
    @PutMapping("/{id}")
    public CatalogoResponse editar(@PathVariable Long id, @RequestBody CatalogoRequest datos,
            Authentication auth) {
        if (esDueno(auth)) {
            return service.editar(id, datos);
        }
        return service.editarSinCosto(id, datos).sinCosto();
    }

    // HU-12: el costo solo sale para el Dueño
    private static CatalogoResponse segunRol(CatalogoResponse r, Authentication auth) {
        return esDueno(auth) ? r : r.sinCosto();
    }

    private static boolean esDueno(Authentication auth) {
        return auth != null && auth.getAuthorities().stream().anyMatch(a -> "ROLE_DUENO".equals(a.getAuthority()));
    }
}
