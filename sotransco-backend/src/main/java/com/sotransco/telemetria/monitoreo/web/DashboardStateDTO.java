package com.sotransco.telemetria.monitoreo.web;

import java.util.List;

/** Snapshot inmutable consolidado para pintar el dashboard operativo. */
public record DashboardStateDTO(
        double tiempoActual,
        double tasaLambda,
        double tasaMu,
        List<OcupacionAndenDTO> ocupacionAndenes,
        List<LecturaRecienteDTO> ultimasLecturas) {
    public DashboardStateDTO {
        ocupacionAndenes = List.copyOf(ocupacionAndenes);
        ultimasLecturas = List.copyOf(ultimasLecturas);
    }

    public record OcupacionAndenDTO(String idAnden, int ocupacion, int capacidad) {}

    public record LecturaRecienteDTO(
            long idRegistro,
            String timestamp,
            String uidTag,
            int idLector,
            String eventoLogico,
            double tiempoSimulacion,
            String observacionAnomalia,
            Double valorMetrico) {}
}
