package com.sotransco.telemetria.simulacion;

/**
 * Enum que representa los tipos de evento discreto reconocidos por el {@link MotorSED}. Bajo el
 * paradigma de Simulación de Eventos Discretos (SED), el estado global del sistema solo se
 * actualiza en los instantes exactos en que ocurre uno de estos hitos, y no de forma continua
 * (Banks et al., 2014).
 *
 * @author Asesor de Arquitectura de Software - Proyecto SOTRANSCO RFID
 */
public enum TipoEvento {

    /**
     * Un autobús abandona el área de parqueo (P) rumbo a su andén asignado. Constituye el primer
     * hito del flujo directo del ramal 53-A y habilita el cálculo posterior del tiempo muerto de
     * tránsito hacia su andén exclusivo (ver {@code
     * GestorRutasPasoGuardado.registrarSalidaParqueo}).
     */
    SALIDA_PARQUEO,

    /** Un autobús es detectado por un lector RFID de arribo al predio o a un andén. */
    LLEGADA_BUS,

    /** Un autobús completa el desembarque de sus pasajeros en el andén asignado. */
    FIN_DESEMBARQUE,

    /** Un autobús inicia el proceso de abordaje de nuevos pasajeros. */
    INICIO_ABORDAJE,

    /** Un autobús completa el abordaje de pasajeros y queda listo para despacho. */
    FIN_ABORDAJE,

    /** Un autobús es despachado y libera formalmente su andén o posición asignada. */
    DESPACHO,

    /**
     * Evento externo que cuantifica el impacto vial generado por una parada en vía pública (ramales
     * 53-C y 53-K).
     */
    RETRASO_VIAL_EXTERNO
}
