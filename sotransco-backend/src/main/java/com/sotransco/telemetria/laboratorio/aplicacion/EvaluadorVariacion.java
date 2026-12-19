package com.sotransco.telemetria.laboratorio.aplicacion;

import com.sotransco.telemetria.web.FalloApi;

import org.springframework.stereotype.Service;

import java.util.*;

/** Comparaciones pareadas bajo supuestos uniformes explícitos, sin persistencia. */
@Service
public class EvaluadorVariacion {
    public record Peticion(
            LaboratorioEscenarios.Caso caso,
            List<Double> umbrales,
            Integer repeticiones,
            Long semilla,
            Double variacionLlegadaMin,
            Double variacionServicioPct) {}

    public record Estadistica(
            int n, double media, double desviacion, double minimo, double maximo) {}

    public record Medicion(double umbral, boolean base, Map<String, Object> resumen) {}

    public record Repeticion(
            int numero,
            LaboratorioEscenarios.Caso caso,
            boolean completa,
            List<Medicion> opciones) {}

    public record Resumen(
            double umbral,
            boolean base,
            int repeticionesCompletas,
            int viajesPendientes,
            Estadistica retraso,
            Estadistica espera,
            Estadistica diferenciaRetraso,
            Estadistica diferenciaEspera,
            Integer mejora,
            Integer empata,
            Integer empeora) {}

    public record Limites(
            String id,
            double llegadaMin,
            double llegadaMax,
            double desembarqueMin,
            double desembarqueMax,
            double abordajeMin,
            double abordajeMax,
            double intercambioMin,
            double intercambioMax) {}

    public record Evaluacion(
            int version,
            String generador,
            String criterio,
            double resolucionMin,
            Peticion configuracion,
            int casosDistintos,
            boolean comparable,
            String conclusion,
            List<Double> mejores,
            List<Resumen> opciones,
            List<Limites> limites,
            List<Repeticion> repeticiones) {}

    private final ComparadorUmbrales comparador;
    private static final double ESCALA = 1_000_000.0;

    public EvaluadorVariacion(ComparadorUmbrales comparador) {
        this.comparador = comparador;
    }

    public Evaluacion evaluar(Peticion p) {
        if (p == null || p.caso() == null) throw FalloApi.invalido("Escenario requerido");
        if (p.repeticiones() == null || p.repeticiones() < 10 || p.repeticiones() > 50)
            throw FalloApi.invalido("Usa entre 10 y 50 repeticiones");
        if (p.semilla() == null || p.semilla() < 0 || p.semilla() > 2147483647L)
            throw FalloApi.invalido("Código de repetición requerido, entre 0 y 2147483647");
        rango(p.variacionLlegadaMin(), 0, 30, "Variación de llegada");
        rango(p.variacionServicioPct(), 0, 80, "Variación de servicio");
        if (p.umbrales() == null || p.umbrales().isEmpty() || p.umbrales().size() > 6)
            throw FalloApi.invalido("En este modo selecciona hasta 6 umbrales contando la base");
        Set<Double> candidatos = new HashSet<>();
        for (Double u : p.umbrales()) {
            rango(u, 0, 120, "Umbral");
            double valor = u == 0 ? 0.0 : u;
            if (!candidatos.add(valor)) throw FalloApi.invalido("No repitas umbrales");
        }
        rango(p.caso().umbral(), 0, 120, "Umbral base");
        candidatos.add(p.caso().umbral() == 0 ? 0.0 : p.caso().umbral());
        if (candidatos.size() < 2 || candidatos.size() > 6)
            throw FalloApi.invalido("Se requieren de 2 a 6 opciones distintas contando la base");
        if (p.caso().viajes() == null
                || p.caso().viajes().isEmpty()
                || p.caso().viajes().size() > 60)
            throw FalloApi.invalido("Se requieren de 1 a 60 viajes");
        long carga = (long) p.repeticiones() * candidatos.size() * p.caso().viajes().size();
        if (carga > 6000)
            throw FalloApi.invalido(
                    "Reduce las repeticiones o las opciones para este número de viajes");

        // Valida todas las condiciones con el comparador que ya utiliza la app.
        var validacion =
                comparador.comparar(new ComparadorUmbrales.Peticion(p.caso(), p.umbrales()));
        var base = validacion.casoBase();
        var configuracion =
                new Peticion(
                        base,
                        List.copyOf(p.umbrales()),
                        p.repeticiones(),
                        p.semilla(),
                        p.variacionLlegadaMin(),
                        p.variacionServicioPct());
        List<Limites> limites = new ArrayList<>();
        double proporcion = p.variacionServicioPct() / 100.0;
        for (var v : base.viajes())
            limites.add(
                    new Limites(
                            v.id(),
                            Math.max(0, v.llegada() - p.variacionLlegadaMin()),
                            Math.min(
                                    Math.min(base.horizonte(), v.salidaProgramada()),
                                    v.llegada() + p.variacionLlegadaMin()),
                            inferior(v.desembarque(), proporcion),
                            superior(v.desembarque(), proporcion),
                            inferior(v.abordaje(), proporcion),
                            superior(v.abordaje(), proporcion),
                            inferior(v.intercambio(), proporcion),
                            superior(v.intercambio(), proporcion)));
        Random aleatorio = new Random(p.semilla());
        List<Repeticion> repeticiones = new ArrayList<>();
        for (int i = 0; i < p.repeticiones(); i++) {
            List<LaboratorioEscenarios.Viaje> viajes = new ArrayList<>();
            for (int j = 0; j < base.viajes().size(); j++) {
                var v = base.viajes().get(j);
                var l = limites.get(j);
                viajes.add(
                        new LaboratorioEscenarios.Viaje(
                                v.id(),
                                v.ramal(),
                                v.entrada(),
                                uniforme(aleatorio, l.llegadaMin(), l.llegadaMax()),
                                v.salidaProgramada(),
                                uniforme(aleatorio, l.desembarqueMin(), l.desembarqueMax()),
                                uniforme(aleatorio, l.abordajeMin(), l.abordajeMax()),
                                uniforme(aleatorio, l.intercambioMin(), l.intercambioMax())));
            }
            var caso =
                    new LaboratorioEscenarios.Caso(
                            acortar("R" + (i + 1) + " · " + base.nombre(), 120),
                            acortar(
                                    "SIMULADO con variación. Origen del caso base: "
                                            + base.procedencia(),
                                    500),
                            base.horizonte(),
                            base.umbral(),
                            base.puntos(),
                            List.copyOf(viajes));
            // Primero se genera el caso completo. Todos los umbrales usan exactamente
            // estos mismos viajes, sin consumir nuevos números aleatorios por opción.
            var r = comparador.comparar(new ComparadorUmbrales.Peticion(caso, p.umbrales()));
            var medidas =
                    r.opciones().stream()
                            .map(o -> new Medicion(o.umbral(), o.base(), o.resumen()))
                            .toList();
            repeticiones.add(new Repeticion(i + 1, caso, r.comparable(), medidas));
        }
        boolean comparable = repeticiones.stream().allMatch(Repeticion::completa);
        List<Resumen> resumenes = new ArrayList<>();
        for (var original : validacion.opciones()) {
            int completas = 0, pendientes = 0, mejora = 0, empata = 0, empeora = 0;
            List<Double> retrasos = new ArrayList<>(),
                    esperas = new ArrayList<>(),
                    difR = new ArrayList<>(),
                    difE = new ArrayList<>();
            for (var r : repeticiones) {
                var o =
                        r.opciones().stream()
                                .filter(x -> Double.compare(x.umbral(), original.umbral()) == 0)
                                .findFirst()
                                .orElseThrow();
                int abiertos = ((Number) o.resumen().get("abiertos")).intValue();
                if (abiertos == 0) completas++;
                pendientes += abiertos;
                if (!comparable)
                    continue; // No resumir una muestra censurada como si fuera completa.
                var b = r.opciones().stream().filter(Medicion::base).findFirst().orElseThrow();
                double retraso = numero(o, "retrasoMedioSalida"),
                        espera = numero(o, "esperaMediaCompletos");
                double retrasoBase = numero(b, "retrasoMedioSalida"),
                        esperaBase = numero(b, "esperaMediaCompletos");
                retrasos.add(retraso);
                esperas.add(espera);
                difR.add(retraso - retrasoBase);
                difE.add(espera - esperaBase);
                int orden = Long.compare(clave(retraso), clave(retrasoBase));
                if (orden == 0) orden = Long.compare(clave(espera), clave(esperaBase));
                if (orden < 0) mejora++;
                else if (orden > 0) empeora++;
                else empata++;
            }
            resumenes.add(
                    new Resumen(
                            original.umbral(),
                            original.base(),
                            completas,
                            pendientes,
                            comparable ? estadistica(retrasos) : null,
                            comparable ? estadistica(esperas) : null,
                            comparable ? estadistica(difR) : null,
                            comparable ? estadistica(difE) : null,
                            comparable ? mejora : null,
                            comparable ? empata : null,
                            comparable ? empeora : null));
        }
        List<Double> mejores = List.of();
        String conclusion = "HORIZONTE_INSUFICIENTE";
        if (comparable) {
            Comparator<Resumen> orden =
                    Comparator.comparingLong((Resumen r) -> clave(r.retraso().media()))
                            .thenComparingLong(r -> clave(r.espera().media()));
            var mejor = resumenes.stream().min(orden).orElseThrow();
            mejores =
                    resumenes.stream()
                            .filter(r -> orden.compare(r, mejor) == 0)
                            .map(Resumen::umbral)
                            .toList();
            double umbralBase = base.umbral() == 0 ? 0.0 : base.umbral();
            conclusion =
                    mejores.contains(umbralBase)
                            ? "BASE_ENTRE_MEJORES"
                            : mejores.size() > 1
                                    ? "ALTERNATIVAS_EMPATADAS"
                                    : "MEJOR_MEDIA_OBSERVADA";
        }
        int distintos = (int) repeticiones.stream().map(r -> r.caso().viajes()).distinct().count();
        return new Evaluacion(
                1,
                "uniforme-acotada-java-random-v1",
                validacion.criterio()
                        + " Se comparan las medias entre repeticiones y todas deben estar"
                        + " completas.",
                1.0 / ESCALA,
                configuracion,
                distintos,
                comparable,
                conclusion,
                mejores,
                List.copyOf(resumenes),
                List.copyOf(limites),
                List.copyOf(repeticiones));
    }

    private static void rango(Double valor, double min, double max, String campo) {
        if (valor == null || !Double.isFinite(valor) || valor < min || valor > max)
            throw FalloApi.invalido(campo + " debe estar entre " + min + " y " + max);
    }

    private static String acortar(String s, int max) {
        return s.substring(0, Math.min(s.length(), max));
    }

    private static double inferior(double x, double p) {
        return Math.max(.01, x * (1 - p));
    }

    private static double superior(double x, double p) {
        return Math.min(120, x * (1 + p));
    }

    private static double uniforme(Random r, double min, double max) {
        double u = r.nextDouble();
        return min == max ? min : min + (max - min) * u;
    }

    private static long clave(double x) {
        return Math.round(x * ESCALA);
    }

    private static double numero(Medicion m, String campo) {
        Object valor = m.resumen().get(campo);
        if (!(valor instanceof Number n) || !Double.isFinite(n.doubleValue()))
            throw new IllegalStateException("Indicador incompleto: " + campo);
        return n.doubleValue();
    }

    private static Estadistica estadistica(List<Double> xs) {
        int n = 0;
        double media = 0, m2 = 0, min = Double.POSITIVE_INFINITY, max = Double.NEGATIVE_INFINITY;
        for (double x : xs) {
            n++;
            double d = x - media;
            media += d / n;
            m2 += d * (x - media);
            min = Math.min(min, x);
            max = Math.max(max, x);
        }
        return new Estadistica(n, media, Math.sqrt(Math.max(0, m2 / (n - 1))), min, max);
    }
}
