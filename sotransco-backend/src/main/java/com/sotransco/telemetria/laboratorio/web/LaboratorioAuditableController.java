package com.sotransco.telemetria.laboratorio.web;

import com.sotransco.telemetria.acceso.aplicacion.SesionesAcceso;
import com.sotransco.telemetria.acceso.web.FiltroAcceso;
import com.sotransco.telemetria.laboratorio.aplicacion.LaboratorioAuditable;
import com.sotransco.telemetria.web.FalloApi;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.concurrent.Semaphore;

@RestController
@RequestMapping("/api/laboratorio")
public class LaboratorioAuditableController {
    private final LaboratorioAuditable laboratorio;
    private final Semaphore cupo = new Semaphore(1);

    public LaboratorioAuditableController(LaboratorioAuditable laboratorio) {
        this.laboratorio = laboratorio;
    }

    private String usuario(HttpServletRequest req) {
        return ((SesionesAcceso.Identidad) req.getAttribute(FiltroAcceso.IDENTIDAD)).username();
    }

    @PostMapping("/casos")
    public Map<String, Object> preparar(
            @RequestBody LaboratorioAuditable.Preparacion p, HttpServletRequest req) {
        return laboratorio.preparar(p, usuario(req));
    }

    @GetMapping("/casos/{id}")
    public Map<String, Object> caso(@PathVariable String id) {
        return laboratorio.caso(id);
    }

    @GetMapping("/ejecuciones")
    public List<Map<String, Object>> listar(
            @RequestParam(defaultValue = "REAL") String entorno,
            @RequestParam(defaultValue = "REAL") String canal) {
        return laboratorio.listar(entorno, canal);
    }

    @GetMapping("/ejecuciones/{id}")
    public Map<String, Object> ejecucion(@PathVariable String id) {
        return laboratorio.ejecucion(id);
    }

    @PostMapping("/ejecuciones")
    public Map<String, Object> ejecutar(
            @RequestBody LaboratorioAuditable.Ejecucion p, HttpServletRequest req) {
        if (!cupo.tryAcquire())
            throw new FalloApi(
                    429, "LABORATORIO_OCUPADO", "Hay otro análisis en curso; vuelve a intentarlo");
        try {
            return laboratorio.ejecutar(p, usuario(req));
        } finally {
            cupo.release();
        }
    }
}
