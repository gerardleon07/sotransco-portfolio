package com.sotransco.telemetria.persistencia.dao;

/** Proyección inmutable de una fila reciente de la bitácora RFID. */
public record LecturaTelemetria(long idRegistro, String timestamp, String uidTag,
                                int idLector, String eventoLogico, double tiempoSimulacion,
                                String observacionAnomalia, Double valorMetrico) {
}
