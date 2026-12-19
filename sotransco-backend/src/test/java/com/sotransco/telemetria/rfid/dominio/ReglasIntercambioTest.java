package com.sotransco.telemetria.rfid.dominio;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import java.util.List;

class ReglasIntercambioTest {
    @Test
    void aceptaInicioSinVisitaActiva() {
        assertEquals(List.of(), ReglasIntercambio.validar(true, "a", "7", null, null, null));
        assertEquals(
                List.of(), ReglasIntercambio.validar(true, "b", "7", "a", null, "FUERA_EXTERIOR"));
    }

    @Test
    void conservaAmbasAnomaliasAlRepetirElInicio() {
        assertEquals(
                List.of("INTERCAMBIO_EXTERIOR_YA_INICIADO", "RECORRIDO_YA_ACTIVO"),
                ReglasIntercambio.validar(true, "a", "7", "a", "7", "INTERCAMBIO_EXTERIOR"));
    }

    @Test
    void soloCierraEnElMismoPuntoYRecorrido() {
        var error = List.of("INTERCAMBIO_EXTERIOR_SIN_INICIO");
        assertEquals(error, ReglasIntercambio.validar(false, "a", "7", null, null, null));
        assertEquals(
                error,
                ReglasIntercambio.validar(false, "a", "8", "a", "7", "INTERCAMBIO_EXTERIOR"));
        assertEquals(
                error,
                ReglasIntercambio.validar(false, "b", "7", "a", "7", "INTERCAMBIO_EXTERIOR"));
        assertEquals(
                List.of(),
                ReglasIntercambio.validar(false, "a", "7", "a", "7", "INTERCAMBIO_EXTERIOR"));
    }
}
