package com.sotransco.telemetria.rfid.serial;

import com.sotransco.telemetria.rfid.dominio.EventoRFID;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

public final class ParserTramaRFID {

    private static final long VENTANA_DEBOUNCE_MS = 3000L;

    private final ConcurrentHashMap<String, Long> ultimaLecturaMillis = new ConcurrentHashMap<>();

    public Optional<EventoRFID> procesar(String trama) {
        if (trama == null) return Optional.empty();

        String limpia = trama.strip();
        if (limpia.isEmpty()) return Optional.empty();

        int separador = limpia.indexOf(';');
        if (separador <= 0 || separador == limpia.length() - 1) return Optional.empty();

        String uid = limpia.substring(0, separador);
        String lectorStr = limpia.substring(separador + 1);

        int idLector;
        try {
            idLector = Integer.parseInt(lectorStr);
        } catch (NumberFormatException ex) {
            return Optional.empty();
        }

        LocalDateTime timestamp = LocalDateTime.now();
        if (!EventoRFID.esTramaValida(uid, idLector, timestamp)) return Optional.empty();

        String clave = uid + "#" + idLector;
        long ahoraMillis = timestamp.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();

        if (esDuplicadoReciente(clave, ahoraMillis)) return Optional.empty();

        return Optional.of(new EventoRFID(uid, idLector, timestamp));
    }

    private boolean esDuplicadoReciente(String clave, long ahoraMillis) {
        var esDuplicado = new boolean[1];
        ultimaLecturaMillis.compute(
                clave,
                (k, v) -> {
                    if (v != null && (ahoraMillis - v) < VENTANA_DEBOUNCE_MS) {
                        esDuplicado[0] = true;
                        return v;
                    }
                    return ahoraMillis;
                });
        return esDuplicado[0];
    }
}
