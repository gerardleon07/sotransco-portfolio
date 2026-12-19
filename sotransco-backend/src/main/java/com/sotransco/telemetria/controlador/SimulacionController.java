package com.sotransco.telemetria.controlador;

import com.sotransco.telemetria.persistencia.dao.PanelTelemetriaDAO;
import com.sotransco.telemetria.simulacion.SesionSimulacion;

import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.concurrent.CompletableFuture;

@RestController
@RequestMapping("/api/simulacion")
public class SimulacionController {
    private final SesionSimulacion sesion;

    public SimulacionController(SesionSimulacion sesion) {
        this.sesion = sesion;
    }

    @PostMapping("/comando")
    public CompletableFuture<Map<String, Object>> comando(@RequestBody Map<String, String> cuerpo) {
        return sesion.comando(cuerpo.get("accion"));
    }

    @PostMapping("/registro")
    public CompletableFuture<Map<String, Object>> registro(
            @RequestBody SesionSimulacion.Peticion cuerpo) {
        return sesion.inyectar(cuerpo);
    }

    @GetMapping("/estado")
    public CompletableFuture<Map<String, Object>> estado() {
        return sesion.estado();
    }

    @GetMapping("/panel")
    public CompletableFuture<PanelTelemetriaDAO.Panel> panel() {
        return sesion.panel();
    }
}
