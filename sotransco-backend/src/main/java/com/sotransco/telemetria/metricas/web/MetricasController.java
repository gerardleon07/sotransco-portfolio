package com.sotransco.telemetria.metricas.web;

import com.sotransco.telemetria.metricas.aplicacion.MetricasBackend;
import com.sotransco.telemetria.simulacion.aplicacion.SesionSimulacion;
import com.sotransco.telemetria.web.FalloApi;

import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.concurrent.CompletableFuture;

@RestController
public class MetricasController {
    private final SesionSimulacion sesion;
    private final MetricasBackend metricas;
    private final java.util.concurrent.ExecutorService executor;

    public MetricasController(
            SesionSimulacion sesion,
            MetricasBackend metricas,
            java.util.concurrent.ExecutorService executor) {
        this.sesion = sesion;
        this.metricas = metricas;
        this.executor = executor;
    }

    @GetMapping("/api/metricas/simulacion")
    public CompletableFuture<Map<String, Object>> simulacion(
            @RequestParam String sesionId, @RequestParam double desde, @RequestParam double hasta) {
        return sesion.estado()
                .thenApplyAsync(
                        estado -> {
                            if (sesionId.equals(estado.get("sesionId"))
                                    && hasta > ((Number) estado.get("tiempoActual")).doubleValue())
                                throw FalloApi.invalido(
                                        "hasta no puede superar el reloj de la sesión actual");
                            return metricas.simulacion(sesionId, desde, hasta);
                        },
                        executor);
    }

    @GetMapping("/api/metricas/real")
    public Map<String, Object> metricasReal(
            @RequestParam String desde, @RequestParam String hasta) {
        return metricas.observado("REAL", "REAL", desde, hasta);
    }

    @GetMapping("/api/metricas/pruebas")
    public Map<String, Object> metricasPrueba(
            @RequestParam String canal, @RequestParam String desde, @RequestParam String hasta) {
        return metricas.observado("PRUEBA", canal, desde, hasta);
    }
}
