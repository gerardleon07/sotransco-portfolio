package com.sotransco.telemetria.persistencia;

import com.sotransco.telemetria.modelo.EventoRFID;
import com.sotransco.telemetria.persistencia.dao.TelemetriaDAO;

import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

public final class GestorPersistenciaAsincrona implements AutoCloseable {

    private static final System.Logger LOGGER =
            System.getLogger(GestorPersistenciaAsincrona.class.getName());

    private final TelemetriaDAO dao;

    private final ExecutorService escritor =
            Executors.newSingleThreadExecutor(
                    Thread.ofVirtual().name("sqlite-escritor-", 0).factory());

    public GestorPersistenciaAsincrona(TelemetriaDAO dao) {
        this.dao = Objects.requireNonNull(dao, "El DAO no puede ser nulo.");
    }

    public CompletableFuture<Void> registrarPasoBitacora(
            EventoRFID evento, String eventoLogico, double tiempoSimulacion, String anomalia) {

        return registrarPasoBitacora(evento, eventoLogico, tiempoSimulacion, anomalia, false);
    }

    public CompletableFuture<Void> registrarPasoBitacora(
            EventoRFID evento,
            String eventoLogico,
            double tiempoSimulacion,
            String anomalia,
            boolean simulado) {

        return encolar(
                () ->
                        dao.registrarPasoBitacora(
                                evento, eventoLogico, tiempoSimulacion, anomalia, null, simulado));
    }

    public CompletableFuture<Void> actualizarEstadoAutobus(String idBus, String nuevoEstado) {

        return encolar(() -> dao.actualizarEstadoAutobus(idBus, nuevoEstado));
    }

    public CompletableFuture<Void> registrarLectura(
            String idAutobus,
            String idAnden,
            long timestampEpochMillis,
            String eventoLogico,
            double tiempoSimulacion) {

        return encolar(
                () ->
                        dao.registrarLectura(
                                idAutobus,
                                idAnden,
                                timestampEpochMillis,
                                eventoLogico,
                                tiempoSimulacion));
    }

    private CompletableFuture<Void> encolar(Runnable escritura) {
        CompletableFuture<Void> resultado;

        try {
            resultado = CompletableFuture.runAsync(escritura, escritor);
        } catch (RejectedExecutionException ex) {
            resultado =
                    CompletableFuture.failedFuture(
                            new IllegalStateException(
                                    "La persistencia está cerrada; lectura no aceptada.", ex));
        }

        resultado.whenComplete(
                (ignorado, error) -> {
                    if (error != null) {
                        LOGGER.log(
                                System.Logger.Level.ERROR,
                                "Falló una operación de persistencia.",
                                error);
                    }
                });

        return resultado;
    }

    @Override
    public void close() {
        // Deja de aceptar solicitudes y espera los trabajos aceptados.
        escritor.close();
    }
}
