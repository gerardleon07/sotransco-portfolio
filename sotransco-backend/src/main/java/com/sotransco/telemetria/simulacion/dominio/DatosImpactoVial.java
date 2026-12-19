package com.sotransco.telemetria.simulacion.dominio;

/** Snapshot inmutable de las métricas analíticas transportadas por un evento SED. */
public record DatosImpactoVial(
        long cantidadMuestras,
        double promedioSegundos,
        double desviacionEstandarSegundos,
        double indiceImpactoObstruccion,
        String nivel,
        String explicacion) {}
