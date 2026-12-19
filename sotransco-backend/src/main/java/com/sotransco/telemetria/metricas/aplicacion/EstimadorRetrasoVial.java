package com.sotransco.telemetria.metricas.aplicacion;

import com.sotransco.telemetria.monitoreo.sqlite.TelemetriaDAO;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Estima el impacto que las maniobras de retroceso (53-D / 53-J) y las detenciones en la Calle a
 * Nahulingo (53-C / 53-K) tienen sobre la capacidad de circulación del pasillo central, a partir de
 * las sumatorias suficientes (n, Σx, Σx²) que expone {@link TelemetriaDAO}.
 *
 * <p>No abre conexiones JDBC ni mantiene las muestras crudas en memoria: la varianza y desviación
 * estándar muestral se derivan en O(1) a partir de las sumatorias, no de una colección de valores
 * individuales.
 */
public final class EstimadorRetrasoVial implements AutoCloseable {

    /** Umbral relativo por debajo del cual el impacto se considera operativamente tolerable. */
    private static final double UMBRAL_IMPACTO_BAJO = 0.15;

    /** Umbral relativo a partir del cual el impacto se considera crítico para el flujo mixto. */
    private static final double UMBRAL_IMPACTO_CRITICO = 0.40;

    public enum NivelImpacto {
        BAJO,
        MODERADO,
        CRITICO
    }

    /**
     * @param cantidadMuestras Número de maniobras/detenciones registradas en la ventana.
     * @param promedioSegundos Duración promedio de cada maniobra/detención, en segundos.
     * @param desviacionEstandarSegundos Dispersión muestral de esas duraciones, en segundos.
     * @param indiceImpactoObstruccion Fracción del tiempo total de la ventana durante la cual el
     *     pasillo/carril estuvo efectivamente obstruido (0 = nunca, 1 = todo el tiempo).
     * @param nivel Catalogación metodológica del índice.
     * @param explicacion Texto que documenta el porqué del nivel asignado.
     */
    public record ResultadoImpactoObstruccion(
            long cantidadMuestras,
            double promedioSegundos,
            double desviacionEstandarSegundos,
            double indiceImpactoObstruccion,
            NivelImpacto nivel,
            String explicacion) {}

    private final TelemetriaDAO dao;
    private final ExecutorService hilosVirtuales = Executors.newVirtualThreadPerTaskExecutor();

    public EstimadorRetrasoVial(TelemetriaDAO dao) {
        if (dao == null) throw new IllegalArgumentException("El TelemetriaDAO no puede ser nulo.");
        this.dao = dao;
    }

    /**
     * Calcula el Índice de Impacto de Obstrucción Temporal para un tipo de evento (maniobra de
     * reversa o detención vial) dentro de una ventana del reloj de simulación.
     *
     * @param eventoLogico Etiqueta real en {@code tbl_bitacora_telemetria.evento_logico} cuyo
     *     {@code valor_metrico} representa la duración en segundos de cada ocurrencia (ver
     *     propuesta de extensión de {@code TelemetriaDAO}).
     * @param tiempoDesde Inicio de la ventana, en minutos de simulación.
     * @param tiempoHasta Fin de la ventana, en minutos de simulación (> tiempoDesde).
     * @return una promesa con el resultado; nunca bloquea el hilo llamante.
     */
    public CompletableFuture<ResultadoImpactoObstruccion> estimar(
            String eventoLogico, double tiempoDesde, double tiempoHasta) {
        return CompletableFuture.supplyAsync(
                () -> estimarSincrono(eventoLogico, tiempoDesde, tiempoHasta), hilosVirtuales);
    }

    private ResultadoImpactoObstruccion estimarSincrono(
            String eventoLogico, double tiempoDesde, double tiempoHasta) {
        if (tiempoHasta <= tiempoDesde) {
            throw new IllegalArgumentException(
                    "La ventana de análisis debe ser positiva: ["
                            + tiempoDesde
                            + ", "
                            + tiempoHasta
                            + "].");
        }
        double duracionVentanaSegundos = (tiempoHasta - tiempoDesde) * 60.0;

        var estadisticas =
                dao.obtenerEstadisticasValorMetrico(eventoLogico, tiempoDesde, tiempoHasta);
        long n = estadisticas.cantidad();
        double suma = estadisticas.suma();
        double sumaCuadrados = estadisticas.sumaCuadrados();

        double promedio = n > 0 ? suma / n : 0.0;
        double varianza = varianzaMuestral(n, suma, sumaCuadrados);
        double desviacionEstandar = Math.sqrt(varianza);

        double indice = duracionVentanaSegundos > 0 ? suma / duracionVentanaSegundos : 0.0;
        NivelImpacto nivel = clasificar(indice);

        String explicacion = construirExplicacion(n, promedio, desviacionEstandar, indice, nivel);

        return new ResultadoImpactoObstruccion(
                n, promedio, desviacionEstandar, indice, nivel, explicacion);
    }

    /**
     * Varianza muestral en O(1) a partir de (n, Σx, Σx²); ver misma técnica en {@link
     * CalculadoraLambdaMu}.
     */
    private static double varianzaMuestral(long n, double suma, double sumaCuadrados) {
        if (n < 2) return 0.0;
        return (sumaCuadrados - (suma * suma) / n) / (n - 1);
    }

    private static NivelImpacto clasificar(double indice) {
        if (indice < UMBRAL_IMPACTO_BAJO) return NivelImpacto.BAJO;
        if (indice < UMBRAL_IMPACTO_CRITICO) return NivelImpacto.MODERADO;
        return NivelImpacto.CRITICO;
    }

    private static String construirExplicacion(
            long n, double promedio, double desviacionEstandar, double indice, NivelImpacto nivel) {
        String base =
                String.format(
                        "Se registraron %d maniobras/detenciones, con duración promedio de %.2f s"
                            + " (desviación estándar muestral %.2f s). El pasillo/carril permaneció"
                            + " obstruido durante aproximadamente %.1f%% del tiempo total de la"
                            + " ventana analizada.",
                        n, promedio, desviacionEstandar, indice * 100.0);

        return switch (nivel) {
            case BAJO ->
                    base
                            + " Impacto BAJO: la pérdida de capacidad de circulación es marginal y"
                            + " el flujo mixto entrante/saliente puede operar sin degradación"
                            + " relevante.";
            case MODERADO ->
                    base
                            + " Impacto MODERADO: la obstrucción reduce de forma perceptible la"
                            + " capacidad de circulación; conviene monitorear si la densidad de"
                            + " tráfico aumenta.";
            case CRITICO ->
                    base
                            + " Impacto CRÍTICO: la fracción de tiempo obstruido compromete"
                            + " seriamente la viabilidad del flujo mixto bajo alta densidad; el"
                            + " pasillo actúa como cuello de botella estructural, no ocasional.";
        };
    }

    @Override
    public void close() {
        hilosVirtuales.close();
    }
}
