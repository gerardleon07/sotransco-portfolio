package com.sotransco.telemetria.modelo;

/**
 * Enum que representa los estados posibles dentro del ciclo de vida operativo de una unidad de
 * autobús dentro del sistema de telemetría.
 *
 * <p>La transición entre estados es gobernada por el Motor de Simulación de Eventos Discretos (SED)
 * y por los lectores RFID que capturan los hitos físicos de arribo, desembarque, abordaje y
 * despacho.
 *
 * @author Asesor de Arquitectura de Software - Proyecto SOTRANSCO RFID
 */
public enum EstadoOperativo {

    /** La unidad circula fuera del predio, aún no ha sido detectada por ningún lector RFID. */
    EN_CAMINO,

    /** La unidad está autorizada a descansar; no equivale a esperar una posición. */
    DESCANSANDO,

    /** La unidad espera que el motor le asigne una posición disponible. */
    EN_ESPERA_ANDEN,

    /** Terminó el desembarque y aún no ha iniciado el abordaje. */
    LISTO_PARA_ABORDAJE,

    /** Terminó el abordaje; conserva su posición hasta el despacho. */
    LISTO_PARA_DESPACHO,

    /** La unidad está liberando pasajeros en el andén asignado. */
    DESEMBARCANDO,

    /** La unidad está recibiendo pasajeros en el andén de carga. */
    ABORDANDO,

    /** Atención simultánea de subida y bajada en una parada exterior. */
    ABORDANDO_Y_DESEMBARCANDO,

    /** La unidad ha completado su ciclo en terminal y ha sido liberada hacia su ramal. */
    DESPACHADO
}
