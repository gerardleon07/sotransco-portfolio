package com.sotransco.telemetria.rfid.aplicacion;

public record Lectura(
        String mensajeId,
        String dispositivoId,
        String canal,
        String uidTag,
        Integer idLector,
        String instante,
        String tipo,
        String recorridoId,
        String fase) {}
