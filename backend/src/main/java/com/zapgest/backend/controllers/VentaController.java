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

import com.zapgest.backend.dto.venta.VentaRequest;
import com.zapgest.backend.dto.venta.VentaResponse;
import com.zapgest.backend.services.VentaService;

// HU-16: POST /api/ventas (los tres roles) y GET /api/ventas (Dueno y Admin). Ver SeguridadConfig.
@RestController
@RequestMapping("/api/ventas")
public class VentaController {

    private final VentaService service;

    public VentaController(VentaService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<VentaResponse> registrar(@RequestBody VentaRequest datos, Principal principal) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.registrar(datos, principal.getName()));
    }

    @GetMapping
    public List<VentaResponse> listar() {
        return service.listar();
    }
}
