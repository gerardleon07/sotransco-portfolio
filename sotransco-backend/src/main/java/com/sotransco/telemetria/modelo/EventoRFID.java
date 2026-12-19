package com.sotransco.telemetria.modelo;

import java.time.LocalDateTime;

/**
 * Trama RFID con la hora de captura en el nodo receptor.
 *
 * @param uidTag etiqueta de la unidad
 * @param idLector identificador del lector, de 1 a 65535
 * @param timestamp instante de captura
 */
public record EventoRFID(String uidTag, int idLector, LocalDateTime timestamp) {

    /** Identificador mínimo válido de lector físico instalado en el predio. */
    public static final int ID_LECTOR_MINIMO = 1;

    /** Identificador máximo válido de lector físico instalado en el predio. */
    public static final int ID_LECTOR_MAXIMO = 65535;

    /**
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

    /** Permite descartar tramas inválidas o futuras antes de crear el evento. */
    public static boolean esTramaValida(String uidTag, int idLector, LocalDateTime timestamp) {
        boolean uidValido = uidTag != null && !uidTag.isBlank();
        boolean lectorValido = idLector >= ID_LECTOR_MINIMO && idLector <= ID_LECTOR_MAXIMO;
        boolean timestampValido = timestamp != null && !timestamp.isAfter(LocalDateTime.now());
        return uidValido && lectorValido && timestampValido;
    }

    /** Consulta si el catálogo asigna el lector al grupo TANDEM. */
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
