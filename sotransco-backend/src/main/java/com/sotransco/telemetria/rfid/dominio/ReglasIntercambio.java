package com.sotransco.telemetria.rfid.dominio;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;

public final class ReglasIntercambio {
    private ReglasIntercambio() {}

    /** El cierre debe corresponder a la misma visita y al mismo punto exterior. */
    public static List<String> validar(
            boolean inicio,
            String recorrido,
            String posicion,
            String recorridoAnterior,
            String posicionAnterior,
            String estadoAnterior) {
        boolean abierto =
                "INTERCAMBIO_EXTERIOR".equals(estadoAnterior)
                        && Objects.equals(recorrido, recorridoAnterior)
                        && Objects.equals(posicion, posicionAnterior);
        if (!inicio) {
            return abierto ? List.of() : List.of("INTERCAMBIO_EXTERIOR_SIN_INICIO");
        }
        List<String> anomalias = new ArrayList<>();
        if (abierto) anomalias.add("INTERCAMBIO_EXTERIOR_YA_INICIADO");
        if (estadoAnterior != null && !Set.of("FUERA", "FUERA_EXTERIOR").contains(estadoAnterior))
            anomalias.add("RECORRIDO_YA_ACTIVO");
        return anomalias;
    }
}
