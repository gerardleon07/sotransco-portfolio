package com.sotransco.telemetria.laboratorio.web;

import com.sotransco.telemetria.administracion.sqlite.SettingsDAO;
import com.sotransco.telemetria.historico.aplicacion.HistoricoBackend;
import com.sotransco.telemetria.laboratorio.aplicacion.ComparadorUmbrales;
import com.sotransco.telemetria.laboratorio.aplicacion.EvaluadorVariacion;
import com.sotransco.telemetria.laboratorio.aplicacion.ExperimentosBackend;
import com.sotransco.telemetria.laboratorio.aplicacion.LaboratorioEscenarios;
import com.sotransco.telemetria.operacion.dominio.ConfiguracionOperacion;
import com.sotransco.telemetria.web.FalloApi;

import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.concurrent.Semaphore;

@RestController
@RequestMapping("/api/experimentos")
public class LaboratorioController {
    private final SettingsDAO settings;
    private final LaboratorioEscenarios laboratorio;
    private final ComparadorUmbrales comparador;
    private final EvaluadorVariacion evaluador;
    private final HistoricoBackend historico;
    private final ExperimentosBackend experimentos;
    // El mismo cupo cubre ejecución individual y comparación completa.
    private final Semaphore cupo = new Semaphore(1);

    public LaboratorioController(
            SettingsDAO settings,
            LaboratorioEscenarios laboratorio,
            ComparadorUmbrales comparador,
            EvaluadorVariacion evaluador,
            HistoricoBackend historico,
            ExperimentosBackend experimentos) {
        this.settings = settings;
        this.laboratorio = laboratorio;
        this.comparador = comparador;
        this.evaluador = evaluador;
        this.historico = historico;
        this.experimentos = experimentos;
    }

    @GetMapping("/plantilla")
    public LaboratorioEscenarios.Caso plantilla() {
        var c = settings.configuracion();
        return new LaboratorioEscenarios.Caso(
                "Nuevo escenario",
                "Hipotético: datos de prueba",
                60,
                c.umbral(),
                c.puntos(),
                List.of());
    }

    @PostMapping("/ejecutar")
    public LaboratorioEscenarios.Resultado ejecutar(@RequestBody LaboratorioEscenarios.Caso caso) {
        reservar();
        try {
            return laboratorio.ejecutar(caso);
        } finally {
            cupo.release();
        }
    }

    @PostMapping("/comparar-umbrales")
    public ComparadorUmbrales.Comparacion comparar(
            @RequestBody ComparadorUmbrales.Peticion peticion) {
        reservar();
        try {
            return comparador.comparar(peticion);
        } finally {
            cupo.release();
        }
    }

    @PostMapping("/evaluar-variacion")
    public EvaluadorVariacion.Evaluacion evaluar(
            @RequestBody EvaluadorVariacion.Peticion peticion) {
        reservar();
        try {
            return evaluador.evaluar(peticion);
        } finally {
            cupo.release();
        }
    }

    @PostMapping("/analizar-bloque-historico")
    public Map<String, Object> analizarBloque(@RequestBody Map<String, String> peticion) {
        reservar();
        try {
            String fecha = peticion.get("fecha"), ruta = peticion.getOrDefault("ruta", "ALL");
            String franja = peticion.getOrDefault("franja", "COMPLETA");
            String entorno = peticion.getOrDefault("entorno", "REAL");
            String canal = peticion.getOrDefault("canal", "REAL");
            Map<String, Object> bloque =
                    historico.obtenerBloque(fecha, ruta, franja, entorno, canal);
            @SuppressWarnings("unchecked")
            List<ConfiguracionOperacion.Punto> puntos =
                    (List<ConfiguracionOperacion.Punto>) bloque.get("puntos");
            if ("OBSERVACION_MANUAL_EXTERIOR".equals(bloque.get("tipoEscenario"))) {
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> filasExteriores =
                        (List<Map<String, Object>>) bloque.get("intercambiosExteriores");
                List<LaboratorioEscenarios.IntercambioExterior> exteriores =
                        filasExteriores.stream().map(this::intercambioExterior).toList();
                LaboratorioEscenarios.Caso base =
                        new LaboratorioEscenarios.Caso(
                                String.valueOf(bloque.get("nombre")),
                                String.valueOf(bloque.get("procedencia")),
                                ((Number) bloque.get("horizonte")).doubleValue(),
                                ((Number) bloque.get("umbral")).doubleValue(),
                                puntos,
                                List.of(),
                                List.of(),
                                exteriores);
                LaboratorioEscenarios.Caso estres = variarExteriores(base, 5.0, 1.25, "estrés");
                LaboratorioEscenarios.Caso medida = variarExteriores(base, 0.0, 1.0, "medida");
                Map<String, Object> r = new LinkedHashMap<>();
                r.put("version", 1);
                r.put("tipoEscenario", bloque.get("tipoEscenario"));
                r.put(
                        "criterio",
                        "Menor espera exterior media; el fin se recalcula según capacidad y"
                                + " duración.");
                r.put(
                        "supuestos",
                        List.of(
                                "Base: tiempos relativos observados.",
                                "Estrés: llegada +5 min y duración +25%.",
                                "Medida: misma observación con capacidad configurada."));
                r.put("estadoInicial", bloque.get("estadoInicial"));
                r.put("trazabilidad", bloque.get("trazabilidad"));
                r.put("base", laboratorio.ejecutar(base));
                r.put("estres", laboratorio.ejecutar(estres));
                r.put("medida", laboratorio.ejecutar(medida));
                r.put("cobertura", bloque.get("cobertura"));
                return r;
            }
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> filas = (List<Map<String, Object>>) bloque.get("viajes");
            List<LaboratorioEscenarios.Viaje> viajes = filas.stream().map(this::viaje).toList();
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> filasIniciales =
                    (List<Map<String, Object>>) bloque.get("estadoInicial");
            List<LaboratorioEscenarios.EstadoInicial> estadoInicial =
                    filasIniciales.stream()
                            .map(this::estadoInicial)
                            .filter(Objects::nonNull)
                            .toList();
            LaboratorioEscenarios.Caso base =
                    new LaboratorioEscenarios.Caso(
                            String.valueOf(bloque.get("nombre")),
                            String.valueOf(bloque.get("procedencia")),
                            ((Number) bloque.get("horizonte")).doubleValue(),
                            ((Number) bloque.get("umbral")).doubleValue(),
                            puntos,
                            viajes,
                            estadoInicial);
            LaboratorioEscenarios.Caso estres =
                    new LaboratorioEscenarios.Caso(
                            base.nombre() + " · estrés",
                            base.procedencia() + " · estrés: llegada +5 min y servicio +25%",
                            base.horizonte() + 30,
                            base.umbral(),
                            base.puntos(),
                            viajes.stream().map(v -> variar(v, 5, 1.25)).toList(),
                            estadoInicial);
            LaboratorioEscenarios.Caso medida =
                    new LaboratorioEscenarios.Caso(
                            estres.nombre() + " · medida",
                            estres.procedencia()
                                    + " · medida: umbral de llamada anticipado a 3 min",
                            estres.horizonte(),
                            3.0,
                            estres.puntos(),
                            estres.viajes(),
                            estadoInicial);
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("version", 1);
            r.put("criterio", "Comparar retraso medio; en empate, espera media.");
            r.put(
                    "supuestos",
                    List.of(
                            "Estrés: llegada +5 min y duraciones de servicio +25%.",
                            "Medida: umbral de llamada anticipado a 3 min."));
            r.put("estadoInicial", bloque.get("estadoInicial"));
            r.put("trazabilidad", bloque.get("trazabilidad"));
            r.put("base", laboratorio.ejecutar(base));
            r.put("estres", laboratorio.ejecutar(estres));
            r.put("medida", laboratorio.ejecutar(medida));
            r.put(
                    "recomendacion",
                    recomendar(
                            (LaboratorioEscenarios.Resultado) r.get("estres"),
                            (LaboratorioEscenarios.Resultado) r.get("medida")));
            String experimentoId =
                    experimentos.guardar(
                            fecha,
                            ruta,
                            franja,
                            Map.of("base", base, "estres", estres, "medida", medida),
                            r);
            r.put("experimentoId", experimentoId);
            return r;
        } finally {
            cupo.release();
        }
    }

    @GetMapping("/historico")
    public List<Map<String, Object>> historicoExperimentos() {
        return experimentos.listar();
    }

    @GetMapping("/historico/{id}")
    public Map<String, Object> experimento(@PathVariable String id) {
        return experimentos.obtener(id);
    }

    private LaboratorioEscenarios.Viaje viaje(Map<String, Object> v) {
        return new LaboratorioEscenarios.Viaje(
                String.valueOf(v.get("id")),
                String.valueOf(v.get("ramal")),
                String.valueOf(v.get("entrada")),
                ((Number) v.get("llegada")).doubleValue(),
                ((Number) v.get("salidaProgramada")).doubleValue(),
                ((Number) v.get("desembarque")).doubleValue(),
                ((Number) v.get("abordaje")).doubleValue(),
                ((Number) v.get("intercambio")).doubleValue());
    }

    private LaboratorioEscenarios.Viaje variar(
            LaboratorioEscenarios.Viaje v, double llegada, double servicio) {
        return new LaboratorioEscenarios.Viaje(
                v.id(),
                v.ramal(),
                v.entrada(),
                v.llegada() + llegada,
                v.salidaProgramada(),
                v.desembarque() * servicio,
                v.abordaje() * servicio,
                v.intercambio() * servicio);
    }

    private LaboratorioEscenarios.IntercambioExterior intercambioExterior(
            Map<String, Object> fila) {
        return new LaboratorioEscenarios.IntercambioExterior(
                String.valueOf(fila.get("recorridoId")),
                String.valueOf(fila.get("ramal")),
                String.valueOf(fila.get("sentido")),
                String.valueOf(fila.get("uidTag")),
                ((Number) fila.get("idLector")).intValue(),
                ((Number) fila.get("inicioRelativoMinutos")).doubleValue(),
                ((Number) fila.get("finRelativoMinutos")).doubleValue(),
                ((Number) fila.get("duracionSegundos")).doubleValue());
    }

    private LaboratorioEscenarios.Caso variarExteriores(
            LaboratorioEscenarios.Caso base, double desplazamiento, double factor, String sufijo) {
        List<LaboratorioEscenarios.IntercambioExterior> exteriores =
                base.intercambiosExteriores().stream()
                        .map(
                                x -> {
                                    double inicio = x.inicioRelativoMinutos() + desplazamiento;
                                    double duracion = x.duracionSegundos() * factor;
                                    return new LaboratorioEscenarios.IntercambioExterior(
                                            x.recorridoId(),
                                            x.ramal(),
                                            x.sentido(),
                                            x.uidTag(),
                                            x.idLector(),
                                            inicio,
                                            inicio + duracion / 60.0,
                                            duracion);
                                })
                        .toList();
        return new LaboratorioEscenarios.Caso(
                base.nombre() + " · " + sufijo,
                base.procedencia() + " · " + sufijo,
                Math.max(
                        base.horizonte(),
                        exteriores.stream()
                                        .mapToDouble(x -> x.finRelativoMinutos())
                                        .max()
                                        .orElse(base.horizonte())
                                + 1),
                base.umbral(),
                base.puntos(),
                List.of(),
                List.of(),
                exteriores);
    }

    private LaboratorioEscenarios.EstadoInicial estadoInicial(Map<String, Object> fila) {
        Object ramal = fila.get("ramal");
        Object estado = fila.get("estado");
        if (ramal == null || estado == null) return null;
        String id = String.valueOf(fila.getOrDefault("id", fila.get("bus_id_interno")));
        String ubicacion =
                fila.get("id_anden") == null ? null : String.valueOf(fila.get("id_anden"));
        String ramalEnum =
                ramal.toString().startsWith("RUTA_") ? ramal.toString() : "RUTA_" + ramal;
        if (ubicacion == null || ubicacion.isBlank()) {
            ubicacion =
                    switch (ramalEnum) {
                        case "RUTA_53A" -> "BAHIA_53A";
                        case "RUTA_53J" -> "BAHIA_53J";
                        default -> "BAHIA_" + ramalEnum.substring("RUTA_".length());
                    };
        }
        String referencia = fila.get("id_anden") == null ? null : ubicacion;
        String placa = String.valueOf(fila.getOrDefault("placa", id));
        return new LaboratorioEscenarios.EstadoInicial(
                id, placa, ramalEnum, 40, referencia, ubicacion, estado.toString(), 15.0);
    }

    private Map<String, Object> recomendar(
            LaboratorioEscenarios.Resultado estres, LaboratorioEscenarios.Resultado medida) {
        int abiertosEstres = ((Number) estres.resumen().get("abiertos")).intValue();
        int abiertosMedida = ((Number) medida.resumen().get("abiertos")).intValue();
        if (abiertosEstres > 0 || abiertosMedida > 0) {
            Map<String, Object> incompleta = new LinkedHashMap<>();
            incompleta.put("estado", "NO_CONCLUYENTE");
            incompleta.put("conclusion", "HORIZONTE_INSUFICIENTE");
            incompleta.put(
                    "evidencia",
                    List.of(
                            "estrés pendientes: " + abiertosEstres,
                            "medida pendientes: " + abiertosMedida));
            incompleta.put(
                    "restricciones",
                    List.of(
                            "Aumenta el horizonte hasta cerrar todos los viajes antes de"
                                    + " comparar."));
            return incompleta;
        }
        double er = numero(estres.resumen().get("retrasoMedioSalida")),
                em = numero(medida.resumen().get("retrasoMedioSalida"));
        double sr = numero(estres.resumen().get("esperaMediaCompletos")),
                sm = numero(medida.resumen().get("esperaMediaCompletos"));
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("estado", "COMPARABLE");
        r.put("mejoraRetrasoMin", er - em);
        r.put("mejoraEsperaMin", sr - sm);
        r.put(
                "conclusion",
                er > em || er == em && sr > sm ? "MEDIDA_FAVORABLE" : "MEDIDA_NO_SUPERA_ESTRES");
        r.put(
                "evidencia",
                List.of("Base reproducida", "Día con estrés", "Día con estrés y medida"));
        r.put(
                "restricciones",
                List.of(
                        "No sustituye revisión de seguridad, geometría o capacidad física.",
                        "La conclusión depende de los supuestos declarados y de los viajes"
                                + " completos."));
        return r;
    }

    private double numero(Object valor) {
        if (!(valor instanceof Number n))
            throw new FalloApi(
                    422,
                    "RESULTADO_INCOMPLETO",
                    "No hay suficientes viajes completos para recomendar una medida");
        return n.doubleValue();
    }

    private void reservar() {
        if (!cupo.tryAcquire())
            throw new FalloApi(
                    429,
                    "LABORATORIO_OCUPADO",
                    "Hay una evaluación en curso. Intenta nuevamente cuando termine.");
    }
}
