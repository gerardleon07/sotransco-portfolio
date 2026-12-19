package com.sotransco.telemetria.monitoreo.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;

/** Datos de una lectura RFID y parámetros para el análisis estadístico. */
public record TelemetriaDTO(
        @NotBlank String idAutobus,
        @NotBlank String idAnden,
        @NotNull @PositiveOrZero Long timestamp,
        @NotBlank String eventoLogico,
        @NotNull Double tiempoDesde,
        @NotNull Double tiempoHasta) {

    public boolean tieneVentanaValida() {
        return tiempoDesde != null
                && tiempoHasta != null
                && Double.isFinite(tiempoDesde)
                && Double.isFinite(tiempoHasta)
                && tiempoHasta > tiempoDesde;
    }
}
