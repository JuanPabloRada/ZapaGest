package com.zapgest.backend.controllers;

import java.security.Principal;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.zapgest.backend.dto.inventario.AjusteRequest;
import com.zapgest.backend.dto.inventario.AjusteResponse;
import com.zapgest.backend.services.AjusteInventarioService;

// Sprint 3: correccion de inventario. Solo Dueno y Administrador (SeguridadConfig).
@RestController
@RequestMapping("/api/inventario/ajustes")
public class AjusteInventarioController {

    private final AjusteInventarioService service;

    public AjusteInventarioController(AjusteInventarioService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<AjusteResponse> corregir(@RequestBody AjusteRequest datos, Principal principal) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.corregir(datos, principal.getName()));
    }

    // Correccion de referencia/color/talla/calidad (mismos pares, producto correcto)
    @PostMapping("/reclasificar")
    public ResponseEntity<AjusteResponse> reclasificar(
            @RequestBody com.zapgest.backend.dto.inventario.ReclasificacionRequest datos, Principal principal) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.reclasificar(datos, principal.getName()));
    }

    @GetMapping
    public List<AjusteResponse> listar() {
        return service.listar();
    }
}
