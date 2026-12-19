package com.sotransco.telemetria.historico.web;

import com.sotransco.telemetria.historico.aplicacion.HistoricoBackend;

import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * Controlador REST para el módulo de Histórico de Operaciones y Telemetría. Proporciona el resumen
 * de jornadas y el detalle granular de cada día.
 */
@RestController
@RequestMapping("/api/historico")
public class HistoricoController {

    private final HistoricoBackend servicio;

    public HistoricoController(HistoricoBackend servicio) {
        this.servicio = servicio;
    }

    /** Resumen de jornadas registradas para la tabla principal del Histórico. */
    @GetMapping("/resumen")
    public Map<String, Object> resumen(
            @RequestParam(required = false) String desde,
            @RequestParam(required = false) String hasta,
            @RequestParam(defaultValue = "REAL") String entorno,
            @RequestParam(defaultValue = "REAL") String canal) {
        return servicio.obtenerResumen(desde, hasta, entorno, canal);
    }

    /** Detalle completo de una jornada por ruta y franja horaria. */
    @GetMapping("/dia/{fecha}")
    public Map<String, Object> detalleDia(
            @PathVariable String fecha,
            @RequestParam(defaultValue = "ALL") String ruta,
            @RequestParam(defaultValue = "COMPLETA") String franja,
            @RequestParam(defaultValue = "REAL") String entorno,
            @RequestParam(defaultValue = "REAL") String canal) {
        return servicio.obtenerDetalleDia(fecha, ruta, franja, entorno, canal);
    }

    @GetMapping("/bloque/{fecha}")
    public Map<String, Object> bloque(
            @PathVariable String fecha,
            @RequestParam(defaultValue = "ALL") String ruta,
            @RequestParam(defaultValue = "COMPLETA") String franja,
            @RequestParam(defaultValue = "REAL") String entorno,
            @RequestParam(defaultValue = "REAL") String canal) {
        return servicio.obtenerBloque(fecha, ruta, franja, entorno, canal);
    }
}
