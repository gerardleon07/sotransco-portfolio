package com.sotransco.telemetria.laboratorio.aplicacion;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sotransco.telemetria.infraestructura.sqlite.SqlBackend;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Map;

class ExperimentosBackendTest {
    private ExperimentosBackend backend;

    @BeforeEach
    void prepararTabla() {
        backend = new ExperimentosBackend(new ObjectMapper());
        SqlBackend.tx(
                con -> {
                    SqlBackend.actualizar(
                            con,
                            """
                            CREATE TABLE IF NOT EXISTS tbl_experimentos_historicos (
                            id TEXT PRIMARY KEY,creado_ms INTEGER NOT NULL,fecha TEXT NOT NULL,
                            ruta TEXT NOT NULL,franja TEXT NOT NULL,casos_json TEXT NOT NULL,
                            resultado_json TEXT NOT NULL)
                            """);
                    SqlBackend.actualizar(con, "DELETE FROM tbl_experimentos_historicos");
                    return null;
                });
    }

    @Test
    void guardaYRecuperaResultadoCompleto() {
        String id =
                backend.guardar(
                        "2026-11-03",
                        "RUTA_53E",
                        "COMPLETA",
                        Map.of("base", Map.of("viajes", 1)),
                        Map.of("estado", "COMPARABLE", "recomendacion", "MEDIDA_FAVORABLE"));

        var registro = backend.obtener(id);
        assertEquals(id, registro.get("id"));
        assertEquals("2026-11-03", registro.get("fecha"));
        assertEquals("COMPARABLE", ((Map<?, ?>) registro.get("resultado")).get("estado"));
        assertEquals(1, backend.listar().size());
    }

    @Test
    void recuperaElResultadoConUnaNuevaInstanciaDelServicio() {
        String id =
                backend.guardar(
                        "2026-11-04",
                        "ALL",
                        "PICO_AM",
                        Map.of("base", Map.of("despachos", 3)),
                        Map.of("estado", "NO_CONCLUYENTE", "conclusion", "HORIZONTE_INSUFICIENTE"));

        var servicioTrasReinicio = new ExperimentosBackend(new ObjectMapper());
        var recuperado = servicioTrasReinicio.obtener(id);

        assertEquals("2026-11-04", recuperado.get("fecha"));
        assertEquals("PICO_AM", recuperado.get("franja"));
        assertEquals("NO_CONCLUYENTE", ((Map<?, ?>) recuperado.get("resultado")).get("estado"));
        assertEquals(
                3,
                ((Map<?, ?>) ((Map<?, ?>) recuperado.get("casos")).get("base")).get("despachos"));
    }
}
