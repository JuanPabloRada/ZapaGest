package com.zapgest.backend.controllers;

import java.util.List;

import org.springframework.web.bind.annotation.*;

import com.zapgest.backend.dto.catalogo.PreciosVarianteRequest;
import com.zapgest.backend.dto.catalogo.PreciosVarianteResponse;
import com.zapgest.backend.services.PrecioVarianteService;

// HU-12 y HU-13: solo el Dueño
@RestController
@RequestMapping("/api/variantes")
public class PrecioVarianteController {

    private final PrecioVarianteService service;

    public PrecioVarianteController(PrecioVarianteService service) {
        this.service = service;
    }

    @GetMapping
    public List<PreciosVarianteResponse> listar(@RequestParam Long referencia) {
        return service.listar(referencia);
    }

    @PutMapping("/{id}/precios")
    public PreciosVarianteResponse actualizar(@PathVariable Long id, @RequestBody PreciosVarianteRequest datos) {
        return service.actualizar(id, datos);
    }
}
