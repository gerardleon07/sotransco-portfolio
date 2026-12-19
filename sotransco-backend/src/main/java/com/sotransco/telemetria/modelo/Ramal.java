package com.sotransco.telemetria.modelo;

/**
 * Enum que representa los siete ramales oficiales que componen la Ruta 53,
 * administrados por SOTRANSCO S.A. DE C.V. en la Terminal Sedas de Occidente.
 *
 * Cada constante encapsula el código operativo del ramal y su destino
 * geográfico asociado, según el planteamiento del problema (Capítulo I, 1.2).
 *
 * @author Asesor de Arquitectura de Software - Proyecto SOTRANSCO RFID
 */
public enum Ramal {

    RUTA_53A("53-A", "Izalco"),
    RUTA_53C("53-C", "Nahulingo - San Antonio del Monte"),
    RUTA_53D("53-D", "Nahuizalco"),
    RUTA_53E("53-E", "Palmeras"),
    RUTA_53G("53-G", "Sensunapán"),
    RUTA_53J("53-J", "Los Ríos"),
    RUTA_53K("53-K", "Nahulingo - Mega Plaza");

    private final String codigo;
    private final String destino;

    /**
     * Constructor del enum.
     *
     * @param codigo  Código operativo visible del ramal (ej. "53-D").
     * @param destino Nombre del destino/municipio asociado al ramal.
     */
    Ramal(String codigo, String destino) {
        this.codigo = codigo;
        this.destino = destino;
    }

    /**
     * @return el código operativo del ramal (ej. "53-G").
     */
    public String getCodigo() {
        return codigo;
    }

    /**
     * @return el destino geográfico asociado al ramal.
     */
    public String getDestino() {
        return destino;
    }

    /**
     * Indica si el ramal opera bajo el esquema de Interfaz Vial Pública
     * Bidireccional (ramales 53-C y 53-K), es decir, aquellos que realizan
     * su parada directamente sobre la Calle a Nahulingo.
     *
     * @return {@code true} si el ramal es 53-C o 53-K.
     */
    public boolean esInterfazVialBidireccional() {
        return this == RUTA_53C || this == RUTA_53K;
    }

    /**
     * Indica si el ramal forma parte del circuito de Concurrencia en Calle
     * Interna Privada (ramales 53-A, 53-E y 53-G), operando en el andén
     * central o en fila tipo tándem.
     *
     * @return {@code true} si el ramal es 53-A, 53-E o 53-G.
     */
    public boolean esCircuitoInternoTandem() {
        return this == RUTA_53A || this == RUTA_53E || this == RUTA_53G;
    }

    @Override
    public String toString() {
        return codigo + " (" + destino + ")";
    }
}