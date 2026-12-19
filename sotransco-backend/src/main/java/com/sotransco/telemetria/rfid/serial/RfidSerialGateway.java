package com.sotransco.telemetria.rfid.serial;

import com.fazecast.jSerialComm.SerialPort;
import com.sotransco.telemetria.rfid.aplicacion.Lectura;
import com.sotransco.telemetria.rfid.aplicacion.RfidBackend;
import com.sotransco.telemetria.rfid.dominio.EventoRFID;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.ZoneId;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

@Service
public class RfidSerialGateway {
    private final RfidBackend rfid;
    private final boolean habilitado;
    private final boolean realHabilitado;
    private final String puertoNombre;
    private final String dispositivo;
    private final int baudRate;
    private final String canal;
    private final AtomicLong secuencia = new AtomicLong();
    private EscuchaSerial escucha;
    private volatile Map<String, Object> ultimoEstado =
            Map.of("habilitado", false, "estado", "DESHABILITADO");

    public RfidSerialGateway(
            RfidBackend rfid,
            @Value("${telemetria.rfid.serial.habilitado:false}") boolean habilitado,
            @Value("${telemetria.rfid.real-habilitado:false}") boolean realHabilitado,
            @Value("${telemetria.rfid.serial.puerto:}") String puerto,
            @Value("${telemetria.rfid.serial.dispositivo:serial-gateway}") String dispositivo,
            @Value("${telemetria.rfid.serial.baud-rate:9600}") int baudRate,
            @Value("${telemetria.rfid.serial.canal:REAL}") String canal) {
        this.rfid = rfid;
        this.habilitado = habilitado;
        this.realHabilitado = realHabilitado;
        this.puertoNombre = puerto;
        this.dispositivo = dispositivo;
        this.baudRate = baudRate;
        this.canal = canal;
    }

    @PostConstruct
    void iniciar() {
        if (!habilitado) return;
        if (!realHabilitado)
            throw new IllegalStateException(
                    "El gateway serial requiere telemetria.rfid.real-habilitado=true");
        if (puertoNombre == null || puertoNombre.isBlank())
            throw new IllegalStateException(
                    "El gateway serial está habilitado pero no tiene puerto configurado");
        if (baudRate < 300 || baudRate > 1000000)
            throw new IllegalStateException("baud-rate serial fuera de rango");
        SerialPort puerto = SerialPort.getCommPort(puertoNombre);
        puerto.setComPortParameters(baudRate, 8, SerialPort.ONE_STOP_BIT, SerialPort.NO_PARITY);
        puerto.setComPortTimeouts(SerialPort.TIMEOUT_NONBLOCKING, 0, 0);
        escucha = new EscuchaSerial(puerto, new ParserTramaRFID(), this::recibir);
        try {
            escucha.iniciar();
            ultimoEstado =
                    Map.of(
                            "habilitado",
                            true,
                            "estado",
                            "ACTIVO",
                            "puerto",
                            puertoNombre,
                            "baudRate",
                            baudRate,
                            "canal",
                            canal);
        } catch (RuntimeException ex) {
            ultimoEstado =
                    Map.of(
                            "habilitado",
                            true,
                            "estado",
                            "ERROR",
                            "puerto",
                            puertoNombre,
                            "mensaje",
                            ex.getMessage());
            throw ex;
        }
    }

    private void recibir(EventoRFID evento) {
        long instanteMs =
                evento.timestamp().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        String instante = java.time.Instant.ofEpochMilli(instanteMs).toString();
        String mensajeId = dispositivo + "-" + instanteMs + "-" + secuencia.incrementAndGet();
        try {
            rfid.recibir(
                    "REAL",
                    new Lectura(
                            mensajeId,
                            dispositivo,
                            canal,
                            evento.uidTag(),
                            evento.idLector(),
                            instante,
                            "DETECCION",
                            null,
                            null));
        } catch (RuntimeException ex) {
            ultimoEstado =
                    Map.of(
                            "habilitado",
                            true,
                            "estado",
                            "ERROR_LECTURA",
                            "puerto",
                            puertoNombre,
                            "mensaje",
                            ex.getMessage());
        }
    }

    public Map<String, Object> estado() {
        return ultimoEstado;
    }

    @PreDestroy
    void detener() {
        if (escucha != null) escucha.close();
        if (habilitado)
            ultimoEstado = Map.of("habilitado", true, "estado", "DETENIDO", "puerto", puertoNombre);
    }
}
