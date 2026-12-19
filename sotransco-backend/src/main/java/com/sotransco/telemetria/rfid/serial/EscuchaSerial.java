package com.sotransco.telemetria.rfid.serial;

import com.fazecast.jSerialComm.SerialPort;
import com.fazecast.jSerialComm.SerialPortDataListener;
import com.fazecast.jSerialComm.SerialPortEvent;
import com.sotransco.telemetria.rfid.dominio.EventoRFID;

import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

public final class EscuchaSerial implements AutoCloseable {

    private final SerialPort puerto;
    private final ParserTramaRFID parser;
    private final Consumer<EventoRFID> consumidor;
    private final StringBuilder buffer = new StringBuilder();
    private final Object bufferLock = new Object();
    private volatile boolean activo = false;

    public EscuchaSerial(
            SerialPort puerto, ParserTramaRFID parser, Consumer<EventoRFID> consumidor) {
        this.puerto = puerto;
        this.parser = parser;
        this.consumidor = consumidor;
    }

    public void iniciar() {
        if (activo) return;
        if (!puerto.isOpen()) {
            puerto.openPort();
        }
        puerto.addDataListener(
                new SerialPortDataListener() {
                    @Override
                    public int getListeningEvents() {
                        return SerialPort.LISTENING_EVENT_DATA_AVAILABLE;
                    }

                    @Override
                    public void serialEvent(SerialPortEvent event) {
                        if (event.getEventType() != SerialPort.LISTENING_EVENT_DATA_AVAILABLE)
                            return;
                        byte[] datos = event.getReceivedData();
                        if (datos != null && datos.length > 0) {
                            procesarBytes(datos);
                        }
                    }
                });
        activo = true;
    }

    private void procesarBytes(byte[] datos) {
        String texto = new String(datos, StandardCharsets.UTF_8);
        synchronized (bufferLock) {
            // Protección contra fugas de memoria: si el buffer se corrompe y crece demasiado, lo
            // limpiamos
            if (buffer.length() > 1024) {
                buffer.setLength(0);
            }

            buffer.append(texto);
            int inicio = 0;
            int salto;
            while ((salto = buffer.indexOf("\n", inicio)) != -1) {
                String lineaCruda = buffer.substring(inicio, salto);
                // Limpieza preventiva de retornos de carro (\r) antes de despachar al parser
                despacharLinea(lineaCruda.replace("\r", "").trim());
                inicio = salto + 1;
            }
            if (inicio > 0) {
                buffer.delete(0, inicio);
            }
        }
    }

    private void despacharLinea(String linea) {
        parser.procesar(linea).ifPresent(consumidor);
    }

    @Override
    public void close() {
        // Apagado ordenado en cascada
        activo = false;
        if (puerto != null) {
            try {
                puerto.removeDataListener();
                // Damos un pequeño respiro de 50ms para que terminen eventos en cola antes de
                // cerrar el stream
                Thread.sleep(50);
            } catch (Exception e) {
                // Silencioso
            }
            if (puerto.isOpen()) {
                puerto.closePort();
            }
        }
    }
}
