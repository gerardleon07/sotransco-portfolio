package com.sotransco.telemetria.laboratorio.aplicacion;

import static org.junit.jupiter.api.Assertions.*;

import com.sotransco.telemetria.operacion.dominio.ConfiguracionOperacion;

import org.junit.jupiter.api.Test;

import java.util.*;

class AnalisisCientificoTest {
    private ConfiguracionOperacion.Punto punto(String grupo) {
        return new ConfiguracionOperacion.Punto(
                "p-1", "EXT-IDA", 7, grupo, 1, Set.of("RUTA_53C", "RUTA_53K"));
    }

    private AnalisisCientifico.Visita visita(String id, String ruta, Double llegada, Double fin) {
        return new AnalisisCientifico.Visita(
                id,
                id,
                "BUS-" + id,
                ruta,
                "EXT-IDA",
                7,
                "IDA",
                "EXTERIOR",
                llegada,
                0.0,
                fin,
                List.of(1L));
    }

    private AnalisisCientifico.Datos datos(List<AnalisisCientifico.Visita> vs) {
        return new AnalisisCientifico.Datos(
                vs,
                vs.stream().map(v -> Map.<String, Object>of("ramal", v.ramal())).toList(),
                Map.of(),
                List.of());
    }

    private AnalisisCientifico.Condiciones condiciones(boolean hipotesis) {
        return new AnalisisCientifico.Condiciones(
                hipotesis,
                "EXT-IDA",
                1,
                1.25,
                "Ensayar capacidad adicional; viabilidad física pendiente",
                "SIN_PERFIL",
                "");
    }

    @Test
    void llegadaExteriorNoDemuestraEsperaCero() {
        var r =
                AnalisisCientifico.evaluar(
                        datos(List.of(visita("a", "RUTA_53C", null, 10.0))),
                        List.of("RUTA_53C"),
                        List.of(punto("IDA")),
                        condiciones(false),
                        30);
        assertFalse(((List<?>) r.get("bloqueosModelo")).isEmpty());
        assertTrue(((List<?>) r.get("escenarios")).isEmpty());
    }

    @SuppressWarnings("unchecked")
    @Test
    void recalculaColasIncluyeCompetidoresYPendientesSinReducirDemanda() {
        var r =
                AnalisisCientifico.evaluar(
                        datos(
                                List.of(
                                        visita("a", "RUTA_53C", null, 10.0),
                                        visita("b", "RUTA_53K", null, 10.0),
                                        visita("c", "RUTA_53C", null, 10.0))),
                        List.of("RUTA_53C"),
                        List.of(punto("IDA")),
                        condiciones(true),
                        30);
        assertEquals(List.of("RUTA_53C", "RUTA_53K"), r.get("rutasCompetidoras"));
        var e = (List<Map<String, Object>>) r.get("escenarios");
        assertEquals(30.0, ((Number) e.get(0).get("esperaTotal")).doubleValue(), 1e-8);
        assertEquals(1.0, ((Number) e.get(0).get("colaMediaTemporal")).doubleValue(), 1e-8);
        assertEquals(2L, e.get(1).get("completados"));
        assertEquals(1L, e.get(1).get("pendientes"));
        assertEquals(3L, e.get(2).get("completados"));
        assertEquals(true, r.get("aceptable"));
        for (var escenario : e) {
            assertEquals(3, escenario.get("llegadas"));
            for (var o : (List<Map<String, Object>>) escenario.get("ocupacion"))
                assertTrue(((Number) o.get("utilizacionPorcentaje")).doubleValue() <= 100);
        }
    }

    @Test
    void visitaIncompletaNoSeDescartaParaMejorarAtencion() {
        var r =
                AnalisisCientifico.evaluar(
                        datos(List.of(visita("a", "RUTA_53C", 0.0, null))),
                        List.of("RUTA_53C"),
                        List.of(punto("IDA")),
                        condiciones(true),
                        30);
        assertFalse(((List<?>) r.get("bloqueosModelo")).isEmpty());
    }

    @Test
    void tandemSinReglasFisicasNoSeModelaComoPuestosIndependientes() {
        var r =
                AnalisisCientifico.evaluar(
                        datos(List.of(visita("a", "RUTA_53C", 0.0, 10.0))),
                        List.of("RUTA_53C"),
                        List.of(punto("TANDEM")),
                        condiciones(true),
                        30);
        // En producción, el grupo procede del catálogo guardado con la jornada.
        var v =
                new AnalisisCientifico.Visita(
                        "b",
                        "b",
                        "BUS-B",
                        "RUTA_53C",
                        "2A",
                        7,
                        "TANDEM",
                        "POSICION",
                        0.0,
                        0.0,
                        10.0,
                        List.of());
        r =
                AnalisisCientifico.evaluar(
                        datos(List.of(v)),
                        List.of("RUTA_53C"),
                        List.of(punto("TANDEM")),
                        condiciones(true),
                        30);
        assertTrue(((List<?>) r.get("bloqueosModelo")).toString().contains("2A/2B"));
    }

    @Test
    void estadisticaNoInventaCerosNiDispersiónConUnaSolaMuestra() {
        assertNull(AnalisisCientifico.estadistica(List.of()).get("media"));
        assertNull(AnalisisCientifico.estadistica(List.of(2.0)).get("desviacion"));
        assertEquals(2.0, AnalisisCientifico.estadistica(List.of(2.0)).get("media"));
    }
}
