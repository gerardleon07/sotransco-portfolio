package com.sotransco.telemetria.estadistica;

import com.sotransco.telemetria.backend.FalloApi;
import com.sotransco.telemetria.backend.MetricasBackend;

import java.util.Map;
import java.util.concurrent.*;

/** Fachada de métricas basadas en intervalos completos, no en conteos de salidas. */
public final class CalculadoraLambdaMu implements AutoCloseable {
    private final MetricasBackend metricas;
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    public CalculadoraLambdaMu(MetricasBackend metricas) {
        this.metricas = metricas;
    }

    public CompletableFuture<Map<String, Object>> calcularSimulacion(
            String sesionId, double desde, double hasta) {
        return CompletableFuture.supplyAsync(
                () -> metricas.simulacion(sesionId, desde, hasta), executor);
    }

    public CompletableFuture<Map<String, Object>> calcularObservado(
            String entorno, String canal, String desde, String hasta) {
        return CompletableFuture.supplyAsync(
                () -> metricas.observado(entorno, canal, desde, hasta), executor);
    }

    @Deprecated
    public CompletableFuture<Map<String, Object>> calcular(
            String llegada, String salida, double desde, double hasta) {
        return CompletableFuture.failedFuture(
                new FalloApi(
                        410,
                        "METODO_DE_CONTEOS_RETIRADO",
                        "Usa calcularSimulacion o calcularObservado: contar despachos no estima"
                            + " muServicio"));
    }

    @Override
    public void close() {
        executor.close();
    }
}
