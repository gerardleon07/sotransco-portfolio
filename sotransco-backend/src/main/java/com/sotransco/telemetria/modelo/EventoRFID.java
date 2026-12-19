package com.sotransco.telemetria.modelo;

import java.time.LocalDateTime;

/**
 * Representa, de forma inmutable, la trama exacta capturada por un lector RFID físico (firmware en
 * C) y transmitida hacia el nodo central Java.
 *
 * <p>Se implementa como {@code record} (Java 16+) porque la trama es un dato de solo lectura una
 * vez capturada: ningún componente del sistema debe poder mutar un evento ya recibido, garantizando
 * la integridad de la telemetría almacenada y evitando condiciones de carrera al compartir la
 * instancia entre el hilo de escucha serial y el motor de simulación.
 *
 * <p>Formato lógico de la trama física esperada desde el controlador C: {@code <uidTag>;<idLector>}
 * — el timestamp de captura se asigna en el instante exacto en que el nodo central recibe la trama
 * (o se sincroniza desde el propio lector si este cuenta con RTC).
 *
 * @param uidTag Identificador único del tag RFID embebido en el autobús (debe corresponder al
 *     {@code id} de un {@link Autobus}).
 * @param idLector Identificador numérico del lector físico que capturó el evento (rango válido: 1 a
 *     8, según la Delimitación Espacial del proyecto — 8 lectores en el predio).
 * @param timestamp Marca de tiempo exacta de la captura del evento.
 * @author Asesor de Arquitectura de Software - Proyecto SOTRANSCO RFID
 */
public record EventoRFID(String uidTag, int idLector, LocalDateTime timestamp) {

    /** Identificador mínimo válido de lector físico instalado en el predio. */
    public static final int ID_LECTOR_MINIMO = 1;

    /** Identificador máximo válido de lector físico instalado en el predio. */
    public static final int ID_LECTOR_MAXIMO = 65535;

    /**
     * Constructor compacto: aplica validación de invariantes en el momento de la creación
     * (fail-fast). Si la trama capturada por el sensor llega corrupta o incompleta, el objeto
     * {@code EventoRFID} nunca llega a existir, evitando propagar datos inválidos hacia las capas
     * de concurrencia o persistencia.
     *
     * @throws IllegalArgumentException si {@code uidTag} es nulo/vacío, si {@code idLector} está
     *     fuera del rango [1, 65535], o si {@code timestamp} es nulo.
     */
    public EventoRFID {
        if (uidTag == null || uidTag.isBlank()) {
            throw new IllegalArgumentException(
                    "Trama RFID corrupta: el uidTag no puede ser nulo o vacío.");
        }
        if (idLector < ID_LECTOR_MINIMO || idLector > ID_LECTOR_MAXIMO) {
            throw new IllegalArgumentException(
                    "Trama RFID corrupta: idLector fuera de rango ("
                            + idLector
                            + "). Rango válido: ["
                            + ID_LECTOR_MINIMO
                            + ", "
                            + ID_LECTOR_MAXIMO
                            + "].");
        }
        if (timestamp == null) {
            throw new IllegalArgumentException(
                    "Trama RFID corrupta: el timestamp de captura no puede ser nulo.");
        }
    }

    /**
     * Método utilitario de validación previa (pre-check), pensado para ser usado por la capa {@code
     * rfid.ParserTramaRFID} ANTES de intentar construir el {@code record}. Permite descartar tramas
     * corruptas provenientes del puerto serie sin recurrir a excepciones como mecanismo de control
     * de flujo (evita el costo de captura de stack trace en un flujo de alta frecuencia de
     * lectura).
     *
     * @param uidTag Valor crudo de uidTag leído del puerto serie.
     * @param idLector Valor crudo de idLector leído del puerto serie.
     * @param timestamp Timestamp propuesto para el evento.
     * @return {@code true} si los tres campos cumplen las reglas de integridad de la trama; {@code
     *     false} en caso contrario.
     */
    public static boolean esTramaValida(String uidTag, int idLector, LocalDateTime timestamp) {
        boolean uidValido = uidTag != null && !uidTag.isBlank();
        boolean lectorValido = idLector >= ID_LECTOR_MINIMO && idLector <= ID_LECTOR_MAXIMO;
        boolean timestampValido = timestamp != null && !timestamp.isAfter(LocalDateTime.now());
        return uidValido && lectorValido && timestampValido;
    }

    /**
     * @return {@code true} si el lector que generó este evento pertenece al Andén Central en fila
     *     tándem (lectores 5 y 6, asociados a las posiciones 2A/2B de las rutas 53-G/53-E). Ajusta
     *     los números de lector aquí si el mapeo físico final difiere.
     */
    public boolean esLecturaDeAndenCentral() {
        try (var con = com.sotransco.telemetria.persistencia.ConexionSQLite.obtenerConexion();
                var ps =
                        con.prepareStatement(
                                "SELECT grupo FROM tbl_mapeo_andenes WHERE id_lector=?")) {
            ps.setInt(1, idLector);
            try (var rs = ps.executeQuery()) {
                return rs.next() && "TANDEM".equals(rs.getString(1));
            }
        } catch (java.sql.SQLException ex) {
            throw new IllegalStateException("No se pudo resolver el lector", ex);
        }
    }
}
