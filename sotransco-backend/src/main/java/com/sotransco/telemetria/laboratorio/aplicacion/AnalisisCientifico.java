package com.sotransco.telemetria.laboratorio.aplicacion;

import com.sotransco.telemetria.operacion.dominio.ConfiguracionOperacion;
import com.sotransco.telemetria.web.FalloApi;

import java.util.*;

/** Calcula las métricas sobre una copia de la jornada sin acceder a la base operativa. */
public final class AnalisisCientifico {
    private AnalisisCientifico() {}

    public static final String VERSION = "jornada-1.3.0";

    public record Visita(
            String id,
            String recorrido,
            String bus,
            String ramal,
            String posicion,
            int lector,
            String grupo,
            String tipo,
            Double llegada,
            Double inicio,
            Double fin,
            List<Long> lecturas) {}

    public record Condiciones(
            boolean inicioExteriorComoLlegada,
            String posicionMedida,
            int capacidadAdicional,
            double factorEstres,
            String justificacion,
            String perfil,
            String contextoPerfil) {}

    public record Datos(
            List<Visita> visitas,
            List<Map<String, Object>> recorridos,
            Map<String, Object> observado,
            List<String> limites) {}

    private static double ms(Map<String, Object> e) {
        return ((Number) e.get("instante_ms")).doubleValue();
    }

    private static String str(Map<String, Object> e, String k) {
        return Objects.toString(e.get(k), "");
    }

    private static boolean aplicada(Map<String, Object> e) {
        return ((Number) e.getOrDefault("aplicada", 0)).intValue() == 1;
    }

    private static Double minuto(Map<String, Object> e, long desde) {
        return e == null ? null : (ms(e) - desde) / 60000.0;
    }

    private static Map<String, Object> map(Object... args) {
        Map<String, Object> r = new LinkedHashMap<>();
        for (int i = 0; i < args.length; i += 2) r.put((String) args[i], args[i + 1]);
        return r;
    }

    public static Map<String, Object> estadistica(List<Double> valores) {
        var v = valores.stream().filter(Objects::nonNull).filter(Double::isFinite).toList();
        int n = v.size();
        double media = v.stream().mapToDouble(Double::doubleValue).average().orElse(0);
        Double varianza =
                n < 2 ? null : v.stream().mapToDouble(x -> Math.pow(x - media, 2)).sum() / (n - 1);
        return map(
                "muestras",
                n,
                "media",
                n == 0 ? null : media,
                "desviacion",
                varianza == null ? null : Math.sqrt(varianza),
                "varianzaMuestral",
                varianza,
                "maximo",
                v.stream().mapToDouble(Double::doubleValue).max().isPresent()
                        ? v.stream().mapToDouble(Double::doubleValue).max().getAsDouble()
                        : null);
    }

    public static Datos observar(
            List<Map<String, Object>> dia,
            List<Map<String, Object>> contexto,
            List<ConfiguracionOperacion.Punto> puntos,
            long desde,
            long hasta) {
        Map<Integer, ConfiguracionOperacion.Punto> porLector = new HashMap<>();
        puntos.forEach(p -> porLector.put(p.lector(), p));
        List<Map<String, Object>> eventos = new ArrayList<>(contexto);
        eventos.addAll(dia);
        eventos.sort(
                Comparator.<Map<String, Object>>comparingDouble(AnalisisCientifico::ms)
                        .thenComparingLong(e -> ((Number) e.get("orden")).longValue()));
        Map<String, List<Map<String, Object>>> grupos = new LinkedHashMap<>();
        for (var e : eventos)
            if (!str(e, "recorrido_id").isEmpty())
                grupos.computeIfAbsent(
                                str(e, "uid_tag") + "|" + str(e, "recorrido_id"),
                                k -> new ArrayList<>())
                        .add(e);
        List<Visita> visitas = new ArrayList<>();
        List<Map<String, Object>> recorridos = new ArrayList<>();
        List<Double> permanencias = new ArrayList<>(),
                servicios = new ArrayList<>(),
                descansos = new ArrayList<>();
        int incompletos = 0;
        for (var entry : grupos.entrySet()) {
            var todas = entry.getValue();
            var ev = todas.stream().filter(AnalisisCientifico::aplicada).toList();
            Map<String, Object> first = todas.getFirst(),
                    llegadaTerminal = null,
                    salidaTerminal = null,
                    espera = null,
                    descanso = null;
            Map<String, Map<String, Object>> abiertas = new LinkedHashMap<>(),
                    fases = new HashMap<>();
            List<Visita> propias = new ArrayList<>();
            for (var e : ev) {
                String tipo = str(e, "tipo"), pos = str(e, "codigo_anden_snapshot");
                if (tipo.equals("LLEGADA_SISTEMA")) llegadaTerminal = e;
                if (tipo.equals("SALIDA_SISTEMA")) salidaTerminal = e;
                if (tipo.equals("INICIO_ESPERA")) espera = e;
                if (tipo.equals("INICIO_DESCANSO")) descanso = e;
                if (tipo.equals("FIN_DESCANSO") && descanso != null) {
                    if (ms(e) > ms(descanso) && ms(e) >= desde && ms(e) < hasta)
                        descansos.add((ms(e) - ms(descanso)) / 60000);
                    descanso = null;
                }
                if (tipo.equals("INICIO_SERVICIO")) fases.put(pos + ":" + str(e, "fase"), e);
                if (tipo.equals("FIN_SERVICIO")) {
                    var ini = fases.remove(pos + ":" + str(e, "fase"));
                    if (ini != null && ms(e) > ms(ini) && ms(e) >= desde && ms(e) < hasta)
                        servicios.add((ms(e) - ms(ini)) / 60000);
                }
                if (tipo.equals("ENTRADA_POSICION") || tipo.equals("INICIO_INTERCAMBIO_EXTERIOR")) {
                    if (abiertas.containsKey(pos)) incompletos++;
                    abiertas.put(pos, e);
                    if (espera != null && tipo.equals("ENTRADA_POSICION")) {
                        e = new LinkedHashMap<>(e);
                        e.put("espera_inicio_ms", ms(espera));
                        abiertas.put(pos, e);
                        espera = null;
                    }
                }
                if (tipo.equals("SALIDA_POSICION") || tipo.equals("FIN_INTERCAMBIO_EXTERIOR")) {
                    var ini = abiertas.remove(pos);
                    if (ini == null) {
                        incompletos++;
                        continue;
                    }
                    Visita v = visita(ini, e, todas, porLector, desde);
                    if (v.fin() != null && v.fin() >= 0 && ms(e) < hasta) {
                        visitas.add(v);
                        propias.add(v);
                        if (v.fin() <= v.inicio()) incompletos++;
                    }
                }
            }
            for (var ini : abiertas.values()) {
                var v = visita(ini, null, todas, porLector, desde);
                visitas.add(v);
                propias.add(v);
                incompletos++;
            }
            incompletos += fases.size() + (descanso == null ? 0 : 1) + (espera == null ? 0 : 1);
            Double permanencia =
                    llegadaTerminal != null
                                    && salidaTerminal != null
                                    && ms(salidaTerminal) > ms(llegadaTerminal)
                            ? (ms(salidaTerminal) - ms(llegadaTerminal)) / 60000
                            : null;
            if (permanencia != null && ms(salidaTerminal) >= desde && ms(salidaTerminal) < hasta)
                permanencias.add(permanencia);
            boolean completa =
                    permanencia != null
                            || propias.stream()
                                    .anyMatch(v -> v.fin() != null && v.fin() > v.inicio());
            if (llegadaTerminal != null && salidaTerminal == null) incompletos++;
            recorridos.add(
                    map(
                            "id",
                            str(first, "recorrido_id"),
                            "bus",
                            str(first, "uid_tag"),
                            "ramal",
                            str(first, "ramal_snapshot"),
                            "completo",
                            completa,
                            "permanenciaTerminal",
                            permanencia,
                            "lecturas",
                            todas.stream().map(e -> e.get("orden")).toList(),
                            "visitas",
                            propias.stream().map(Visita::id).toList()));
        }
        List<String> limites =
                new ArrayList<>(
                        List.of(
                                "La espera corresponde a autobuses, no a pasajeros.",
                                "No hay horarios ni tolerancias verificables: retraso y"
                                        + " cumplimiento no evaluables.",
                                "Capítulos II y III: pendientes de contrastar con sus versiones"
                                    + " vigentes; criterios provisionales según especificación del"
                                    + " usuario.",
                                "Los inicios exteriores observados no demuestran una llegada al"
                                        + " recurso ni espera cero.",
                                "No se declaran óptimos globales ni beneficios económicos.",
                                "En el modelo, cada recurso se supone disponible durante las 24"
                                        + " horas del horizonte; no representa un horario operativo"
                                        + " verificado.",
                                "La regularidad solo se agrupa cuando IDA o REGRESO están"
                                    + " identificados. Sin sentido no se infiere un intervalo por"
                                    + " sentido.",
                                "Los reintentos deduplicados no crean otra lectura: su cantidad no"
                                        + " puede reconstruirse desde esta tabla."));
        if (dia.stream().anyMatch(e -> str(e, "dispositivo").contains("observacion-manual")))
            limites.add(
                    "Fichas manuales: las coincidencias construidas y las horas normalizadas no"
                            + " prueban competencia real entre autobuses.");
        List<Double> esperas = new ArrayList<>(),
                ocupaciones = new ArrayList<>(),
                exteriores = new ArrayList<>();
        for (var v : visitas)
            if (v.fin() != null && v.fin() > v.inicio()) {
                ocupaciones.add(v.fin() - v.inicio());
                if (v.tipo().equals("EXTERIOR")) exteriores.add(v.fin() - v.inicio());
                if (v.llegada() != null && v.inicio() >= v.llegada())
                    esperas.add(v.inicio() - v.llegada());
            }
        return new Datos(
                List.copyOf(visitas),
                recorridos,
                map(
                        "esperaRecurso",
                        estadistica(esperas),
                        "ocupacionPosicion",
                        estadistica(ocupaciones),
                        "servicioPasajeros",
                        estadistica(servicios),
                        "intercambioExterior",
                        estadistica(exteriores),
                        "permanenciaTerminal",
                        estadistica(permanencias),
                        "descanso",
                        estadistica(descansos),
                        "intervalosIncompletos",
                        incompletos,
                        "lecturas",
                        dia.size(),
                        "sinAplicar",
                        dia.stream().filter(e -> !aplicada(e)).count(),
                        "recorridos",
                        recorridos.size()),
                limites);
    }

    private static Visita visita(
            Map<String, Object> ini,
            Map<String, Object> fin,
            List<Map<String, Object>> eventos,
            Map<Integer, ConfiguracionOperacion.Punto> puntos,
            long desde) {
        int lector = ((Number) ini.get("id_lector")).intValue();
        var p = puntos.get(lector);
        Double a =
                ini.get("espera_inicio_ms") instanceof Number n
                        ? (n.doubleValue() - desde) / 60000
                        : null;
        return new Visita(
                str(ini, "recorrido_id") + ":" + ini.get("orden"),
                str(ini, "recorrido_id"),
                str(ini, "uid_tag"),
                str(ini, "ramal_snapshot"),
                str(ini, "codigo_anden_snapshot"),
                lector,
                p == null ? "SIN_CATALOGO" : p.grupo(),
                str(ini, "tipo").contains("EXTERIOR") ? "EXTERIOR" : "POSICION",
                a,
                minuto(ini, desde),
                minuto(fin, desde),
                eventos.stream()
                        .filter(e -> ms(e) >= ms(ini) && (fin == null || ms(e) <= ms(fin)))
                        .map(e -> ((Number) e.get("orden")).longValue())
                        .toList());
    }

    public static Condiciones criteriosPredeterminados() {
        return new Condiciones(
                false,
                "",
                0,
                1.0,
                "Análisis automático de registros observados; sin llegadas inferidas ni escenarios"
                        + " hipotéticos.",
                "SIN_PERFIL",
                "");
    }

    public static Map<String, Object> analizarDia(
            Datos datos,
            List<String> rutas,
            List<ConfiguracionOperacion.Punto> puntos,
            double horizonte) {
        return evaluar(datos, rutas, puntos, criteriosPredeterminados(), horizonte, true);
    }

    public static Map<String, Object> evaluar(
            Datos datos,
            List<String> rutas,
            List<ConfiguracionOperacion.Punto> puntos,
            Condiciones condiciones,
            double horizonte) {
        return evaluar(datos, rutas, puntos, condiciones, horizonte, false);
    }

    private static Map<String, Object> evaluar(
            Datos datos,
            List<String> rutas,
            List<ConfiguracionOperacion.Punto> puntos,
            Condiciones condiciones,
            double horizonte,
            boolean soloObservado) {
        if (rutas == null || rutas.isEmpty())
            throw FalloApi.invalido("Selecciona al menos una ruta");
        Set<String> disponibles = new HashSet<>();
        datos.recorridos().forEach(r -> disponibles.add(Objects.toString(r.get("ramal"), "")));
        if (rutas.size() > 30
                || rutas.stream().anyMatch(Objects::isNull)
                || !soloObservado && !disponibles.containsAll(rutas))
            throw FalloApi.invalido("Ruta ajena al caso");
        if (condiciones == null
                || !Double.isFinite(condiciones.factorEstres())
                || condiciones.factorEstres() < 1
                || condiciones.factorEstres() > 2
                || condiciones.perfil() == null
                || condiciones.contextoPerfil() != null
                        && condiciones.contextoPerfil().length() > 2000
                || condiciones.capacidadAdicional() < 0
                || condiciones.capacidadAdicional() > 5)
            throw FalloApi.invalido("Condiciones fuera de rango");
        if (!Set.of("SIN_PERFIL", "FUERA_CENTRO", "CENTRO").contains(condiciones.perfil()))
            throw FalloApi.invalido("Perfil no reconocido");
        if (!"SIN_PERFIL".equals(condiciones.perfil())
                && (condiciones.contextoPerfil() == null || condiciones.contextoPerfil().isBlank()))
            throw FalloApi.invalido("Justifica el contexto del perfil TCQSM");
        if (condiciones.justificacion() == null
                || condiciones.justificacion().isBlank()
                || condiciones.justificacion().length() > 2000)
            throw FalloApi.invalido("Documenta la justificación y los supuestos");
        var seleccion = datos.visitas().stream().filter(v -> rutas.contains(v.ramal())).toList();
        Set<Integer> recursos = new HashSet<>();
        seleccion.forEach(v -> recursos.add(v.lector()));
        var competencia =
                datos.visitas().stream().filter(v -> recursos.contains(v.lector())).toList();
        Map<Integer, ConfiguracionOperacion.Punto> catalogo = new HashMap<>();
        puntos.forEach(p -> catalogo.put(p.lector(), p));
        List<String> bloqueos = new ArrayList<>();
        if (competencia.isEmpty())
            bloqueos.add("No hay visitas a recursos en el alcance seleccionado.");
        if (competencia.stream().anyMatch(v -> v.fin() == null || v.fin() <= v.inicio()))
            bloqueos.add(
                    "Hay visitas sin cierre o duración positiva; no se descartan para simular una"
                            + " demanda menor.");
        if (competencia.stream()
                .anyMatch(
                        v ->
                                v.llegada() == null
                                        && !(v.tipo().equals("EXTERIOR")
                                                && condiciones.inicioExteriorComoLlegada())))
            bloqueos.add(
                    "Faltan llegadas al recurso. Se requiere evidencia o declarar explícitamente la"
                            + " hipótesis exterior.");
        if (competencia.stream()
                .anyMatch(
                        v ->
                                v.grupo().equals("TANDEM")
                                        || catalogo.containsKey(v.lector())
                                                && catalogo.get(v.lector())
                                                        .grupo()
                                                        .equals("TANDEM")))
            bloqueos.add(
                    "2A/2B requieren reglas físicas de acceso y salida verificadas; comparación"
                            + " bloqueada para estos recursos.");
        if (competencia.stream()
                .anyMatch(
                        v ->
                                !catalogo.containsKey(v.lector())
                                        || !catalogo.get(v.lector()).ramales().contains(v.ramal())))
            bloqueos.add("Recurso sin catálogo compatible; no se asigna una posición inventada.");
        Map<String, Long> etapas = new HashMap<>();
        competencia.forEach(v -> etapas.merge(v.bus() + "|" + v.recorrido(), 1L, Long::sum));
        if (etapas.values().stream().anyMatch(n -> n > 1))
            bloqueos.add(
                    "Hay recorridos con varias etapas de recursos: se requiere un modelo de"
                            + " itinerario documentado.");
        if (condiciones.capacidadAdicional() > 0
                && puntos.stream()
                        .noneMatch(
                                p ->
                                        recursos.contains(p.lector())
                                                && p.codigo().equals(condiciones.posicionMedida())))
            throw FalloApi.invalido("Elige un recurso del alcance para la medida");
        var porRuta = new ArrayList<Map<String, Object>>();
        for (String ruta : rutas) {
            var vs = seleccion.stream().filter(v -> v.ramal().equals(ruta)).toList();
            porRuta.add(
                    map(
                            "ramal",
                            ruta,
                            "visitas",
                            vs.size(),
                            "duracion",
                            estadistica(
                                    vs.stream()
                                            .filter(v -> v.fin() != null && v.fin() > v.inicio())
                                            .map(v -> v.fin() - v.inicio())
                                            .toList()),
                            "espera",
                            estadistica(
                                    vs.stream()
                                            .filter(
                                                    v ->
                                                            v.llegada() != null
                                                                    && v.inicio() >= v.llegada())
                                            .map(v -> v.inicio() - v.llegada())
                                            .toList())));
        }
        Map<String, Object> r =
                map(
                        "versionMetodo",
                        VERSION,
                        "observado",
                        datos.observado(),
                        "porRuta",
                        porRuta,
                        "visitas",
                        seleccion,
                        "rutasSeleccionadas",
                        rutas,
                        "rutasCompetidoras",
                        competencia.stream().map(Visita::ramal).distinct().sorted().toList(),
                        "limitaciones",
                        datos.limites(),
                        "bloqueosModelo",
                        bloqueos,
                        "condiciones",
                        condiciones,
                        "horizonte",
                        horizonte);
        r.put("regularidad", regularidad(competencia));
        if (soloObservado) {
            r.put("regularidad", regularidad(seleccion));
            r.put(
                    "limitaciones",
                    datos.limites().stream().filter(x -> !x.startsWith("En el modelo,")).toList());
            var completas =
                    seleccion.stream()
                            .filter(v -> v.fin() != null && v.fin() > v.inicio())
                            .toList();
            var espera =
                    estadistica(
                            completas.stream()
                                    .filter(v -> v.llegada() != null && v.inicio() >= v.llegada())
                                    .map(v -> v.inicio() - v.llegada())
                                    .toList());
            var duracion = estadistica(completas.stream().map(v -> v.fin() - v.inicio()).toList());
            var exterior =
                    estadistica(
                            completas.stream()
                                    .filter(v -> v.tipo().equals("EXTERIOR"))
                                    .map(v -> v.fin() - v.inicio())
                                    .toList());
            var terminal =
                    estadistica(
                            datos.recorridos().stream()
                                    .filter(
                                            x ->
                                                    rutas.contains(x.get("ramal"))
                                                            && x.get("permanenciaTerminal")
                                                                    instanceof Number)
                                    .map(x -> ((Number) x.get("permanenciaTerminal")).doubleValue())
                                    .toList());
            List<Map<String, Object>> diagnostico = new ArrayList<>();
            diagnostico.add(
                    diagnostico(
                            "Espera por recurso",
                            espera,
                            "No hay llegadas explícitas suficientes para medir la espera.",
                            "Se calcula desde la llegada registrada al recurso hasta el inicio. No"
                                    + " existe un máximo local verificado para clasificarla."));
            diagnostico.add(
                    diagnostico(
                            "Duración de visita al recurso",
                            duracion,
                            "Faltan pares completos de inicio y fin.",
                            "Duraciones observadas, dispersión y máximos; no equivalen"
                                    + " necesariamente a servicio de pasajeros y no tienen umbral"
                                    + " universal."));
            diagnostico.add(
                    diagnostico(
                            "Intercambio exterior",
                            exterior,
                            "No hay pares exteriores completos.",
                            "Solo se evalúa la duración observada. El inicio no se convierte en"
                                    + " llegada ni demuestra espera cero."));
            diagnostico.add(
                    diagnostico(
                            "Permanencia en terminal",
                            terminal,
                            "Faltan pares de entrada y salida de terminal.",
                            "Se calcula salida menos entrada registrada; sin umbral local"
                                    + " verificado."));
            diagnostico.add(
                    map(
                            "indicador",
                            "Regularidad por ruta y sentido",
                            "estado",
                            regularidad(seleccion).stream().anyMatch(x -> x.get("cv") != null)
                                    ? "DESCRIPTIVO"
                                    : "NO_EVALUABLE",
                            "muestras",
                            regularidad(seleccion).stream()
                                    .mapToInt(
                                            x ->
                                                    ((Number)
                                                                    ((Map<?, ?>)
                                                                                    x.get(
                                                                                            "intervalos"))
                                                                            .get("muestras"))
                                                            .intValue())
                                    .sum(),
                            "media",
                            null,
                            "detalle",
                            "Requiere sentido identificado y al menos dos intervalos con media"
                                + " positiva para el CV; se reportan intervalos entre inicios, sin"
                                + " categoría normativa."));
            diagnostico.add(
                    map(
                            "indicador",
                            "Retraso y cumplimiento de salida",
                            "estado",
                            "NO_EVALUABLE",
                            "muestras",
                            0,
                            "media",
                            null,
                            "detalle",
                            "No hay horarios y tolerancias del operador verificados. No se inventa"
                                    + " una programación."));
            diagnostico.add(
                    map(
                            "indicador",
                            "Utilización y fallo de parada",
                            "estado",
                            "NO_EVALUABLE",
                            "muestras",
                            0,
                            "media",
                            null,
                            "detalle",
                            "Requieren disponibilidad operativa y estado de recursos a las llegadas"
                                + " completos. El perfil TCQSM no se elige automáticamente ni se"
                                + " deduce de una simulación."));
            r.put("tipoAnalisis", "ANALISIS_DIA");
            r.put("diagnostico", diagnostico);
            r.put("escenarios", List.of());
            r.put("bloqueosModelo", List.of());
            r.put("requisitosPropuesta", bloqueos);
            r.put(
                    "sinMuestras",
                    completas.isEmpty() && ((Number) terminal.get("muestras")).intValue() == 0);
            r.put(
                    "conclusion",
                    "Día analizado: "
                            + completas.size()
                            + " visitas completas y "
                            + espera.get("muestras")
                            + " muestras de espera explícita en las rutas seleccionadas. Se"
                            + " presentan hallazgos observados y límites de evidencia; no se asigna"
                            + " una categoría global de óptimo sin referencias verificadas.");
            r.put(
                    "propuesta",
                    ((Number) espera.get("muestras")).intValue() == 0
                            ? "Para poder estudiar reducción de esperas, registrar la llegada al"
                                    + " recurso además del inicio y fin. Puedes explorar una"
                                    + " propuesta posteriormente, declarando sus hipótesis por"
                                    + " separado."
                            : "Revisar los recursos y franjas con mayores esperas registradas y"
                                  + " evaluar una medida de coordinación, manteniendo demanda,"
                                  + " recorridos atendidos y restricciones. La propuesta debe"
                                  + " compararse por separado antes de recomendar su aplicación.");
            return r;
        }
        r.put("tipoAnalisis", "PROPUESTA");
        if (!bloqueos.isEmpty()) {
            r.put("escenarios", List.of());
            r.put(
                    "conclusion",
                    "Evidencia insuficiente para comparar alternativas. El análisis descriptivo"
                            + " queda disponible.");
            r.put(
                    "propuesta",
                    "Registrar llegadas al recurso, cierres y condiciones físicas faltantes antes"
                            + " de evaluar una intervención.");
            return r;
        }
        var base = simular("Base modelada", competencia, catalogo, condiciones, 1, 0, horizonte);
        var estres =
                simular(
                        "Mayor exigencia",
                        competencia,
                        catalogo,
                        condiciones,
                        condiciones.factorEstres(),
                        0,
                        horizonte);
        var medida =
                simular(
                        "Medida bajo mayor exigencia",
                        competencia,
                        catalogo,
                        condiciones,
                        condiciones.factorEstres(),
                        condiciones.capacidadAdicional(),
                        horizonte);
        r.put("escenarios", List.of(base, estres, medida));
        double esperaBase = ((Number) estres.get("esperaTotal")).doubleValue(),
                esperaMedida = ((Number) medida.get("esperaTotal")).doubleValue();
        boolean atiende =
                ((Number) medida.get("completados")).intValue()
                        >= ((Number) estres.get("completados")).intValue();
        List<Map<String, Object>> cambios = new ArrayList<>();
        boolean perjuicio = false;
        for (String ruta : competencia.stream().map(Visita::ramal).distinct().sorted().toList()) {
            var a = filasRuta(estres, ruta);
            var b = filasRuta(medida, ruta);
            double ea = sumaEspera(a), eb = sumaEspera(b);
            long ca = a.stream().filter(x -> Boolean.TRUE.equals(x.get("completo"))).count(),
                    cb = b.stream().filter(x -> Boolean.TRUE.equals(x.get("completo"))).count();
            if (eb > ea + 1e-8 || cb < ca) perjuicio = true;
            cambios.add(
                    map(
                            "ramal",
                            ruta,
                            "esperaExigencia",
                            ea,
                            "esperaMedida",
                            eb,
                            "cambioMinutos",
                            eb - ea,
                            "mejoraPorcentaje",
                            ea > 0 ? 100 * (ea - eb) / ea : null,
                            "completadosExigencia",
                            ca,
                            "completadosMedida",
                            cb));
        }
        r.put("cambiosPorRuta", cambios);
        r.put(
                "conclusion",
                atiende && !perjuicio && esperaMedida < esperaBase - 1e-8
                        ? "La medida es la mejor alternativa entre las evaluadas bajo mayor"
                                + " exigencia; su beneficio es hipotético."
                        : "No se demuestra una mejora aceptable frente al escenario de mayor"
                                + " exigencia.");
        r.put(
                "propuesta",
                condiciones.capacidadAdicional() > 0
                        ? "Ensayo hipotético: añadir "
                                + condiciones.capacidadAdicional()
                                + " unidad(es) de capacidad en "
                                + condiciones.posicionMedida()
                                + ". Validar espacio, seguridad y costo con el operador antes de"
                                + " cualquier aplicación."
                        : "No se ensayó un aumento de capacidad. Documenta una medida operativa"
                                + " para comparar una alternativa distinta.");
        r.put("aceptable", atiende && !perjuicio && esperaMedida < esperaBase - 1e-8);
        return r;
    }

    /** Experimental profile agreed with the user. Durations retain millisecond precision. */
    public static Map<String, Object> bloqueo53C(List<Visita> visitas, boolean demostracion) {
        final long limiteMs = 60000;
        Map<Integer, List<Visita>> grupos = new TreeMap<>();
        visitas.stream()
                .filter(v -> "RUTA_53C".equals(v.ramal()) && "EXTERIOR".equals(v.tipo()))
                .forEach(v -> grupos.computeIfAbsent(v.lector(), k -> new ArrayList<>()).add(v));
        List<Map<String, Object>> carriles = new ArrayList<>(), detalle = new ArrayList<>();
        long totalBloqueado = 0;
        for (var entry : grupos.entrySet()) {
            var vs = entry.getValue();
            List<long[]> intervalos = new ArrayList<>();
            List<Double> duraciones = new ArrayList<>();
            long dentro = 0, exceso = 0;
            int incompletos = 0;
            for (var v : vs) {
                if (v.inicio() == null
                        || v.fin() == null
                        || !Double.isFinite(v.fin())
                        || !Double.isFinite(v.inicio())
                        || v.fin() <= v.inicio()) {
                    incompletos++;
                    detalle.add(
                            map(
                                    "id",
                                    v.id(),
                                    "recorrido",
                                    v.recorrido(),
                                    "lector",
                                    v.lector(),
                                    "sentido",
                                    v.grupo(),
                                    "segundos",
                                    null,
                                    "excesoSegundos",
                                    null,
                                    "estado",
                                    "NO_EVALUABLE",
                                    "lecturas",
                                    v.lecturas()));
                    continue;
                }
                long inicio = Math.round(v.inicio() * 60000),
                        fin = Math.round(v.fin() * 60000),
                        duracion = fin - inicio;
                if (duracion <= limiteMs) dentro++;
                long extra = Math.max(0, duracion - limiteMs);
                exceso += extra;
                duraciones.add(duracion / 1000.0);
                long a = Math.max(0, inicio), b = Math.min(86400000L, fin);
                if (b > a) intervalos.add(new long[] {a, b});
                detalle.add(
                        map(
                                "id",
                                v.id(),
                                "recorrido",
                                v.recorrido(),
                                "lector",
                                v.lector(),
                                "sentido",
                                v.grupo(),
                                "segundos",
                                duracion / 1000.0,
                                "excesoSegundos",
                                extra / 1000.0,
                                "estado",
                                duracion > limiteMs ? "SUPERA_META" : "DENTRO_META",
                                "lecturas",
                                v.lecturas()));
            }
            intervalos.sort(Comparator.comparingLong(x -> x[0]));
            long ocupado = 0, desde = -1, hasta = -1;
            for (long[] tramo : intervalos) {
                if (desde < 0) {
                    desde = tramo[0];
                    hasta = tramo[1];
                } else if (tramo[0] <= hasta) hasta = Math.max(hasta, tramo[1]);
                else {
                    ocupado += hasta - desde;
                    desde = tramo[0];
                    hasta = tramo[1];
                }
            }
            if (desde >= 0) ocupado += hasta - desde;
            totalBloqueado += ocupado;
            int n = duraciones.size();
            long presupuesto = vs.size() * limiteMs;
            boolean sentidoConocido =
                    vs.stream()
                                    .allMatch(
                                            v ->
                                                    ("IDA".equals(v.grupo())
                                                            || "REGRESO".equals(v.grupo())))
                            && vs.stream().map(Visita::grupo).distinct().count() == 1;
            boolean evaluable = n > 0 && incompletos == 0 && sentidoConocido;
            boolean cumplePresupuesto = ocupado <= presupuesto,
                    cumplePorcentaje = dentro * 100 >= 80L * n;
            carriles.add(
                    map(
                            "lector",
                            entry.getKey(),
                            "sentido",
                            vs.getFirst().grupo(),
                            "intercambios",
                            vs.size(),
                            "evaluables",
                            n,
                            "incompletos",
                            incompletos,
                            "dentroMeta",
                            dentro,
                            "superanMeta",
                            n - dentro,
                            "cumplimientoPorcentaje",
                            n == 0 ? null : 100.0 * dentro / n,
                            "bloqueoSegundos",
                            ocupado / 1000.0,
                            "presupuestoSegundos",
                            presupuesto / 1000.0,
                            "excesoIndividualSegundos",
                            exceso / 1000.0,
                            "duracionSegundos",
                            estadistica(duraciones),
                            "cumplePresupuesto",
                            evaluable ? cumplePresupuesto : null,
                            "cumplePorcentaje",
                            evaluable ? cumplePorcentaje : null,
                            "estado",
                            !evaluable
                                    ? "NO_EVALUABLE"
                                    : cumplePresupuesto && cumplePorcentaje
                                            ? "CUMPLE_METAS"
                                            : "SUPERA_METAS"));
        }
        return map(
                "versionPerfil",
                "53C-bloqueo-experimental-1",
                "limiteIntercambioSegundos",
                60,
                "cumplimientoMinimoPorcentaje",
                80,
                "presupuestoSegundosPorIntercambio",
                60,
                "carriles",
                carriles,
                "intercambios",
                detalle,
                "minutosCarrilBloqueados",
                totalBloqueado / 60000.0,
                "cobertura",
                demostracion
                        ? "Jornada completa de demostración asumida; las fichas no acreditan"
                                + " cobertura real de todo el día."
                        : "Solo intercambios registrados; cobertura real del día no acreditada.",
                "supuesto",
                "El carril permanece bloqueado durante todo el intercambio. IDA y REGRESO son"
                        + " carriles independientes, según la condición declarada por el usuario.",
                "alcance",
                "Evaluación experimental: las metas son provisionales. Los resultados describen el"
                    + " escenario y requieren calibración y validación con datos operativos antes"
                    + " de sustentar decisiones reales.",
                "metodo",
                "Bloqueo acumulado = unión de intervalos por lector dentro del día, sin duplicar"
                        + " solapamientos. Exceso individual = suma de max(0, duración − 60 s)."
                        + " Cumplimiento = intercambios de duración <=60 s / evaluables; un carril"
                        + " cumple solo si satisface presupuesto y 80 %, con todos sus intervalos"
                        + " completos.");
    }

    public static Map<String, Object> intervalos53C(List<Visita> visitas, double umbral) {
        if (!Double.isFinite(umbral) || umbral <= 0 || umbral > 120)
            throw FalloApi.invalido("Umbral requerido entre 0 y 120 minutos");
        Map<Integer, List<Visita>> grupos = new TreeMap<>();
        visitas.stream()
                .filter(v -> v.ramal().equals("RUTA_53C") && v.tipo().equals("EXTERIOR"))
                .forEach(v -> grupos.computeIfAbsent(v.lector(), k -> new ArrayList<>()).add(v));
        List<Map<String, Object>> intervalos = new ArrayList<>();
        grupos.forEach(
                (lector, vs) -> {
                    vs.sort(Comparator.comparing(Visita::inicio).thenComparing(Visita::id));
                    for (int i = 1; i < vs.size(); i++) {
                        var previo = vs.get(i - 1);
                        var actual = vs.get(i);
                        Double minutos =
                                previo.fin() == null || previo.fin() <= previo.inicio()
                                        ? null
                                        : Math.round((actual.inicio() - previo.fin()) * 60000)
                                                / 60000.0;
                        String estado =
                                minutos == null
                                        ? "NO_EVALUABLE"
                                        : minutos < 0
                                                ? "SOLAPAMIENTO"
                                                : minutos >= umbral
                                                        ? "UMBRAL_CRUZADO"
                                                        : "DENTRO_OBJETIVO";
                        intervalos.add(
                                map(
                                        "lector",
                                        lector,
                                        "sentido",
                                        actual.grupo(),
                                        "anterior",
                                        previo.recorrido(),
                                        "siguiente",
                                        actual.recorrido(),
                                        "minutos",
                                        minutos,
                                        "estado",
                                        estado));
                    }
                });
        return map(
                "umbralMinutos",
                umbral,
                "criterio",
                "Meta experimental definida por el usuario para 53C; no es una norma ni demuestra"
                        + " un perjuicio real.",
                "definicion",
                "Fin de intercambio exterior → inicio del siguiente en el mismo lector y sentido;"
                        + " no se infieren llegada ni salida de andén.",
                "intervalos",
                intervalos,
                "cruces",
                intervalos.stream().filter(x -> "UMBRAL_CRUZADO".equals(x.get("estado"))).count());
    }

    private static Map<String, Object> diagnostico(
            String indicador, Map<String, Object> estadistica, String ausente, String presente) {
        boolean medible = ((Number) estadistica.get("muestras")).intValue() > 0;
        return map(
                "indicador",
                indicador,
                "estado",
                medible ? "DESCRIPTIVO" : "NO_EVALUABLE",
                "muestras",
                estadistica.get("muestras"),
                "media",
                estadistica.get("media"),
                "detalle",
                medible ? presente : ausente);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> filasRuta(Map<String, Object> e, String ruta) {
        return ((List<Map<String, Object>>) e.get("filas"))
                .stream().filter(f -> ruta.equals(f.get("ramal"))).toList();
    }

    private static double sumaEspera(List<Map<String, Object>> filas) {
        return filas.stream()
                .mapToDouble(f -> ((Number) f.get("esperaEnHorizonte")).doubleValue())
                .sum();
    }

    private static List<Map<String, Object>> regularidad(List<Visita> visitas) {
        Map<String, List<Double>> tiempos = new TreeMap<>();
        for (var v : visitas)
            if (("IDA".equals(v.grupo()) || "REGRESO".equals(v.grupo())))
                tiempos.computeIfAbsent(v.ramal() + " · " + v.grupo(), k -> new ArrayList<>())
                        .add(v.inicio());
        List<Map<String, Object>> salida = new ArrayList<>();
        tiempos.forEach(
                (k, t) -> {
                    t.sort(Double::compare);
                    List<Double> h = new ArrayList<>();
                    for (int i = 1; i < t.size(); i++) h.add(t.get(i) - t.get(i - 1));
                    var stats = estadistica(h);
                    Double media = (Double) stats.get("media"),
                            sd = (Double) stats.get("desviacion");
                    salida.add(
                            map(
                                    "rutaSentido",
                                    k,
                                    "intervalos",
                                    stats,
                                    "cv",
                                    media != null && media > 0 && sd != null ? sd / media : null,
                                    "referencia",
                                    "Intervalos entre inicios observados, no llegadas inferidas;"
                                            + " sin categoría normativa."));
                });
        return salida;
    }

    private record Solicitud(Visita visita, double llegada) {}

    private static Map<String, Object> simular(
            String nombre,
            List<Visita> visitas,
            Map<Integer, ConfiguracionOperacion.Punto> puntos,
            Condiciones c,
            double factor,
            int extra,
            double horizonte) {
        List<Solicitud> orden =
                visitas.stream()
                        .map(v -> new Solicitud(v, v.llegada() != null ? v.llegada() : v.inicio()))
                        .sorted(
                                Comparator.comparingDouble(Solicitud::llegada)
                                        .thenComparing(s -> s.visita().id()))
                        .toList();
        Map<Integer, double[]> libres = new TreeMap<>(), usos = new TreeMap<>();
        Map<String, Double> busLibre = new HashMap<>();
        List<Map<String, Object>> filas = new ArrayList<>();
        for (var s : orden) {
            var v = s.visita();
            var p = puntos.get(v.lector());
            int capacidad = p.capacidad() + (p.codigo().equals(c.posicionMedida()) ? extra : 0);
            double[] slots =
                    libres.computeIfAbsent(
                            v.lector(),
                            k -> {
                                double[] a = new double[capacidad];
                                Arrays.fill(a, Double.NEGATIVE_INFINITY);
                                return a;
                            });
            double[] uso = usos.computeIfAbsent(v.lector(), k -> new double[capacidad]);
            int slot = 0;
            for (int i = 1; i < slots.length; i++) if (slots[i] < slots[slot]) slot = i;
            double a = s.llegada(),
                    ready = Math.max(a, busLibre.getOrDefault(v.bus(), Double.NEGATIVE_INFINITY));
            double b = Math.max(ready, slots[slot]), f = b + (v.fin() - v.inicio()) * factor;
            boolean sinPosicion = Arrays.stream(slots).noneMatch(t -> t <= a);
            double esperaRecurso = Math.max(0, Math.min(b, horizonte) - Math.max(ready, 0));
            filas.add(
                    map(
                            "id",
                            v.id(),
                            "recorrido",
                            v.recorrido(),
                            "bus",
                            v.bus(),
                            "ramal",
                            v.ramal(),
                            "posicion",
                            p.codigo(),
                            "grupo",
                            p.grupo(),
                            "unidad",
                            slot + 1,
                            "llegada",
                            a,
                            "disponibleAutobus",
                            ready,
                            "inicio",
                            b,
                            "fin",
                            f,
                            "espera",
                            b - ready,
                            "esperaAutobus",
                            ready - a,
                            "esperaEnHorizonte",
                            esperaRecurso,
                            "servicio",
                            f - b,
                            "tiempoPunto",
                            f - a,
                            "completo",
                            f <= horizonte,
                            "sinPosicionLibre",
                            sinPosicion));
            uso[slot] += Math.max(0, Math.min(f, horizonte) - Math.max(b, 0));
            slots[slot] = f;
            busLibre.put(v.bus(), f);
        }
        List<Map<String, Object>> ocupacion = new ArrayList<>();
        usos.forEach(
                (lector, uso) -> {
                    for (int i = 0; i < uso.length; i++)
                        ocupacion.add(
                                map(
                                        "posicion",
                                        puntos.get(lector).codigo(),
                                        "unidad",
                                        i + 1,
                                        "utilizacionPorcentaje",
                                        100 * uso[i] / horizonte));
                });
        long completados =
                filas.stream().filter(f -> Boolean.TRUE.equals(f.get("completo"))).count();
        double total = sumaEspera(filas);
        long fallo =
                filas.stream().filter(f -> Boolean.TRUE.equals(f.get("sinPosicionLibre"))).count();
        List<Double> esperas =
                filas.stream()
                        .filter(f -> Boolean.TRUE.equals(f.get("completo")))
                        .map(f -> ((Number) f.get("espera")).doubleValue())
                        .toList();
        double porcentaje = filas.isEmpty() ? 0 : 100.0 * fallo / filas.size();
        String juicio = "Sin perfil de diseño justificado";
        if (c.perfil().equals("FUERA_CENTRO"))
            juicio =
                    porcentaje <= 2.5
                            ? "Cumple objetivo preferente de referencia"
                            : porcentaje <= 7.5
                                    ? "Dentro de admisión de referencia, supera objetivo preferente"
                                    : "Supera referencia de diseño";
        if (c.perfil().equals("CENTRO"))
            juicio =
                    porcentaje <= 15
                            ? "No supera el extremo superior de referencia (15 %)"
                            : "Supera el extremo superior de referencia (15 %)";
        return map(
                "nombre",
                nombre,
                "filas",
                filas,
                "llegadas",
                filas.size(),
                "completados",
                completados,
                "pendientes",
                filas.size() - completados,
                "espera",
                estadistica(esperas),
                "esperaTotal",
                total,
                "colaMediaTemporal",
                total / horizonte,
                "falloParadaPorcentaje",
                porcentaje,
                "falloReferencia",
                juicio,
                "ocupacion",
                ocupacion,
                "factorDuracion",
                factor,
                "capacidadAdicional",
                extra,
                "alcance",
                "Modelo determinista FCFS por recurso compatible. Incluye todas las rutas"
                    + " competidoras y disponibilidad del mismo autobús. La ocupación observada es"
                    + " la demanda de recurso; no se recorta el servicio.");
    }
}
