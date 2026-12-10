package com.zapgest.backend.controllers;

import java.security.Principal;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.zapgest.backend.dto.dashboard.ResumenResponse;
import com.zapgest.backend.services.DashboardService;

// GET /api/dashboard/resumen: cualquier usuario con sesion. El Vendedor recibe el resumen sin montos.
@RestController
@RequestMapping("/api/dashboard")
public class DashboardController {

    private final DashboardService service;

    public DashboardController(DashboardService service) {
        this.service = service;
    }

    @GetMapping("/resumen")
    public ResumenResponse resumen(Principal principal) {
        return service.resumen(principal.getName());
    }
}
