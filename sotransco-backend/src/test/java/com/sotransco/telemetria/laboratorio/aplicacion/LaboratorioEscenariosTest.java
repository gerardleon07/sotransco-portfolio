package com.sotransco.telemetria.laboratorio.aplicacion;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sotransco.telemetria.operacion.dominio.ConfiguracionOperacion;

import org.junit.jupiter.api.Test;

import java.util.List;

class LaboratorioEscenariosTest {

    @Test
    void aplicaEstadoInicialAntesDeProcesarViajes() {
        var configuracion = ConfiguracionOperacion.predeterminada(5, 15);
        var caso =
                new LaboratorioEscenarios.Caso(
                        "Estado inicial",
                        "Prueba",
                        50,
                        5,
                        configuracion.puntos(),
                        List.of(
                                new LaboratorioEscenarios.Viaje(
                                        "viaje-1", "RUTA_53D", "53D-I", 1, 20, 2, 4, 6)),
                        List.of(
                                new LaboratorioEscenarios.EstadoInicial(
                                        "bus-previo",
                                        "P-previo",
                                        "RUTA_53D",
                                        40,
                                        null,
                                        "BAHIA_53D",
                                        "DESCANSANDO",
                                        15)));

        var resultado = new LaboratorioEscenarios().ejecutar(caso);
        var primerPaso = resultado.pasos().getFirst();

        assertTrue(primerPaso.unidades().containsKey("bus-previo"));
        assertEquals("DESCANSANDO", primerPaso.unidades().get("bus-previo").estado());
        assertEquals("BAHIA_53D", primerPaso.unidades().get("bus-previo").ubicacion());
        assertEquals(1, resultado.resumen().get("llegadas"));
    }
}
