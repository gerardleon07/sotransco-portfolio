package com.sotransco.telemetria.laboratorio.aplicacion;

import com.sotransco.telemetria.web.FalloApi;

import org.springframework.stereotype.Service;

import java.util.*;

/** Búsqueda exhaustiva sobre un conjunto finito; cada ejecución tiene estado propio. */
@Service
public class ComparadorUmbrales {
    public record Peticion(LaboratorioEscenarios.Caso caso, List<Double> umbrales) {}

    public record Opcion(
            double umbral,
            boolean base,
            Map<String, Object> resumen,
            List<Map<String, Object>> porViaje,
            List<Map<String, Object>> ocupacion,
            Double cambioRetrasoMin,
            Double cambioEsperaMin) {}

    public record Comparacion(
            int version,
            String criterio,
            double resolucionMin,
            LaboratorioEscenarios.Caso casoBase,
            List<Double> umbralesSolicitados,
            boolean comparable,
            String conclusion,
            List<Double> mejores,
            List<Opcion> opciones,
            Map<String, Object> recomendacion) {}

    private final LaboratorioEscenarios laboratorio;

    public ComparadorUmbrales(LaboratorioEscenarios laboratorio) {
        this.laboratorio = laboratorio;
    }

    private static final double ESCALA = 1_000_000.0;
    private static final String CRITERIO =
            "Menor retraso medio de salida; en empate, menor espera media. "
                    + "Solo se recomienda si todos los viajes terminan en todas las opciones.";

    public Comparacion comparar(Peticion peticion) {
        if (peticion == null || peticion.caso() == null)
            throw FalloApi.invalido("Escenario requerido");
        var solicitados = peticion.umbrales();
        if (solicitados == null || solicitados.isEmpty() || solicitados.size() > 12)
            throw FalloApi.invalido("Selecciona entre 1 y 12 umbrales");
        var valores = new TreeSet<Double>();
        var entrada = new ArrayList<Double>();
        for (Double valor : solicitados) {
            if (valor == null || !Double.isFinite(valor) || valor < 0 || valor > 120)
                throw FalloApi.invalido("Cada umbral debe estar entre 0 y 120 minutos");
            double u = valor == 0 ? 0.0 : valor;
            if (!valores.add(u)) throw FalloApi.invalido("No repitas umbrales");
            entrada.add(u);
        }
        double umbralBase = peticion.caso().umbral();
        if (!Double.isFinite(umbralBase) || umbralBase < 0 || umbralBase > 120)
            throw FalloApi.invalido("Umbral base inválido");
        umbralBase = umbralBase == 0 ? 0.0 : umbralBase;
        valores.add(umbralBase);
        if (valores.size() < 2) throw FalloApi.invalido("Añade un umbral diferente del caso base");

        // Ejecutar la base valida y copia la entrada con las reglas del laboratorio.
        var base = laboratorio.ejecutar(peticion.caso());
        var caso = base.caso();
        var opciones = new ArrayList<Opcion>();
        for (double u : valores) {
            var r =
                    Double.compare(u, umbralBase) == 0
                            ? base
                            : laboratorio.ejecutar(
                                    new LaboratorioEscenarios.Caso(
                                            caso.nombre(),
                                            caso.procedencia(),
                                            caso.horizonte(),
                                            u,
                                            caso.puntos(),
                                            caso.viajes()));
            // No retenemos las trazas de todas las ejecuciones. Se pueden reproducir
            // desde casoBase + umbral mediante el endpoint existente /ejecutar.
            opciones.add(
                    new Opcion(
                            u,
                            Double.compare(u, umbralBase) == 0,
                            r.resumen(),
                            r.porViaje(),
                            r.ocupacion(),
                            null,
                            null));
        }
        boolean comparable =
                opciones.stream()
                        .allMatch(o -> ((Number) o.resumen().get("abiertos")).intValue() == 0);
        List<Double> mejores = List.of();
        String conclusion = "HORIZONTE_INSUFICIENTE";
        if (comparable) {
            Comparator<Opcion> criterio =
                    Comparator.comparingLong((Opcion o) -> clave(o, "retrasoMedioSalida"))
                            .thenComparingLong(o -> clave(o, "esperaMediaCompletos"));
            Opcion mejor = opciones.stream().min(criterio).orElseThrow();
            mejores =
                    opciones.stream()
                            .filter(o -> criterio.compare(o, mejor) == 0)
                            .map(Opcion::umbral)
                            .toList();
            boolean baseEntreMejores = mejores.contains(umbralBase);
            conclusion =
                    baseEntreMejores
                            ? "BASE_ENTRE_MEJORES"
                            : mejores.size() > 1 ? "ALTERNATIVAS_EMPATADAS" : "MEJOR_ALTERNATIVA";
            double retrasoBase = numero(base.resumen(), "retrasoMedioSalida");
            double esperaBase = numero(base.resumen(), "esperaMediaCompletos");
            var conDiferencias = new ArrayList<Opcion>();
            for (var o : opciones)
                conDiferencias.add(
                        new Opcion(
                                o.umbral(),
                                o.base(),
                                o.resumen(),
                                o.porViaje(),
                                o.ocupacion(),
                                (clave(o, "retrasoMedioSalida") - Math.round(retrasoBase * ESCALA))
                                        / ESCALA,
                                (clave(o, "esperaMediaCompletos") - Math.round(esperaBase * ESCALA))
                                        / ESCALA));
            opciones = conDiferencias;
        }
        double baseRetraso = comparable ? numero(base.resumen(), "retrasoMedioSalida") : Double.NaN;
        double baseEspera =
                comparable ? numero(base.resumen(), "esperaMediaCompletos") : Double.NaN;
        List<Double> mejoresFinales = List.copyOf(mejores);
        Opcion recomendada =
                mejoresFinales.isEmpty()
                        ? null
                        : opciones.stream()
                                .filter(o -> mejoresFinales.contains(o.umbral()))
                                .findFirst()
                                .orElse(null);
        Map<String, Object> recomendacion = new LinkedHashMap<>();
        recomendacion.put("estado", comparable ? "DISPONIBLE" : "NO_CONCLUYENTE");
        recomendacion.put("criterio", CRITERIO);
        recomendacion.put("alternativasEvaluadas", mejoresFinales);
        recomendacion.put("baseUmbral", umbralBase);
        Map<String, Object> evidencia = new LinkedHashMap<>();
        evidencia.put("viajes", caso.viajes().size());
        evidencia.put("horizonteMinutos", caso.horizonte());
        evidencia.put("viajesPendientesBase", base.resumen().get("abiertos"));
        evidencia.put("retrasoBase", comparable ? baseRetraso : null);
        evidencia.put("esperaBase", comparable ? baseEspera : null);
        recomendacion.put("evidencia", evidencia);
        recomendacion.put(
                "restricciones",
                List.of(
                        "La recomendación solo aplica a los viajes y posiciones de este caso.",
                        "No evalúa geometría, seguridad ni factibilidad física del lugar.",
                        "Debe contrastarse con el día de estrés y una medida bajo las mismas"
                                + " condiciones."));
        if (recomendada != null) {
            recomendacion.put("umbralRecomendado", recomendada.umbral());
            recomendacion.put("cambioRetrasoMin", recomendada.cambioRetrasoMin());
            recomendacion.put("cambioEsperaMin", recomendada.cambioEsperaMin());
        }
        return new Comparacion(
                1,
                CRITERIO,
                1.0 / ESCALA,
                caso,
                List.copyOf(entrada),
                comparable,
                conclusion,
                mejores,
                List.copyOf(opciones),
                Map.copyOf(recomendacion));
    }

    private static double numero(Map<String, Object> resumen, String nombre) {
        Object valor = resumen.get(nombre);
        if (!(valor instanceof Number n) || !Double.isFinite(n.doubleValue()))
            throw new IllegalStateException(
                    "Indicador no disponible para un caso completo: " + nombre);
        return n.doubleValue();
    }

    // Cuantizar a seis decimales mantiene un orden transitivo y evita desempates
    // por ruido de coma flotante; el criterio y su resolución viajan en la evidencia.
    private static long clave(Opcion o, String campo) {
        return Math.round(numero(o.resumen(), campo) * ESCALA);
    }
}
