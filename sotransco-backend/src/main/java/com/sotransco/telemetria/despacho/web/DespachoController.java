package com.sotransco.telemetria.despacho.web;

import com.sotransco.telemetria.acceso.aplicacion.SesionesAcceso;
import com.sotransco.telemetria.acceso.web.FiltroAcceso;
import com.sotransco.telemetria.despacho.aplicacion.DespachoBackend;
import com.sotransco.telemetria.web.FalloApi;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/despacho")
public class DespachoController {
    private final DespachoBackend servicio;

    public DespachoController(DespachoBackend servicio) {
        this.servicio = servicio;
    }

    private String operador(HttpServletRequest req) {
        var identidad = (SesionesAcceso.Identidad) req.getAttribute(FiltroAcceso.IDENTIDAD);
        if (!"ROLE_ADMIN".equals(identidad.rol()))
            throw new FalloApi(
                    403,
                    "OPERADOR_REQUERIDO",
                    "Solo administradores pueden emitir o cancelar órdenes");
        return identidad.username();
    }

    @GetMapping
    public Map<String, Object> estado() {
        return servicio.estado();
    }

    @GetMapping("/ordenes/{id}")
    public Map<String, Object> buscar(@PathVariable String id) {
        return servicio.buscar(id);
    }

    @PostMapping("/ordenes")
    public Map<String, Object> ordenar(
            @RequestBody DespachoBackend.Orden orden, HttpServletRequest req) {
        return servicio.ordenar(orden, operador(req));
    }

    @PostMapping("/ordenes/{id}/cancelar")
    public Map<String, Object> cancelar(@PathVariable String id, HttpServletRequest req) {
        return servicio.cancelar(id, operador(req));
    }
}
