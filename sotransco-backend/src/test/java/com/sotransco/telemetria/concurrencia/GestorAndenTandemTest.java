package com.sotransco.telemetria.concurrencia;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sotransco.telemetria.modelo.Anden;
import com.sotransco.telemetria.modelo.Autobus;
import com.sotransco.telemetria.modelo.EstadoOperativo;
import com.sotransco.telemetria.modelo.Ramal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Optional;

/**
 * Suite de pruebas unitarias para {@link GestorAndenTandem}, que valida la Regla de Gestión de
 * Andenes en Fila Tipo Tándem (ramales 53-G y 53-E): el avance forzado hacia la Posición Delantera
 * 2A, el estacionamiento secundario en la Posición Trasera 2B, la retención en cola concurrente
 * ante saturación, el comportamiento diferenciado de estado según el ramal, y la Regla de
 * Bifurcación Condicional por Histórico de Tiempos del 53-E.
 *
 * <p>Cada prueba reconstruye el gestor y las posiciones desde cero en {@link
 * #configurarEscenario()} para garantizar aislamiento total entre casos de prueba.
 *
 * @author Asesor de Arquitectura de Software - Proyecto SOTRANSCO RFID
 */
class GestorAndenTandemTest {

    private static final int CAPACIDAD_ESTANDAR = 1;
    private static final int CAPACIDAD_PASAJEROS_BUS = 40;

    /** Retraso simulado que supera el umbral crítico de 15 minutos definido en el gestor. */
    private static final long RETRASO_CRITICO_MINUTOS = 20L;

    /**
     * Desviación simulada que representa tiempo a favor (unidad adelantada respecto al horario).
     */
    private static final long TIEMPO_A_FAVOR_MINUTOS = -5L;

    private Anden posicionDelantera2A;
    private Anden posicionTrasera2B;
    private GestorAndenTandem gestorAndenTandem;

    /**
     * Reconstruye un escenario limpio del Andén Central en tándem antes de cada prueba: dos
     * posiciones lógicas vacías (capacidad = 1 unidad cada una) y su gestor de concurrencia recién
     * instanciado.
     */
    @BeforeEach
    void configurarEscenario() {
        posicionDelantera2A = new Anden("POSICION_DELANTERA_2A", CAPACIDAD_ESTANDAR);
        posicionTrasera2B = new Anden("POSICION_TRASERA_2B", CAPACIDAD_ESTANDAR);
        gestorAndenTandem = new GestorAndenTandem(posicionDelantera2A, posicionTrasera2B);
    }

    /**
     * Construye una unidad de prueba perteneciente a un ramal compatible con el circuito tándem
     * (53-G o 53-E).
     *
     * @param id Identificador único de la unidad simulada (ej. "BUS-G1").
     * @param ramal Ramal de la unidad; debe ser {@link Ramal#RUTA_53G} o {@link Ramal#RUTA_53E}.
     * @return una nueva instancia de {@link Autobus} lista para pruebas.
     */
    private Autobus crearAutobusDePrueba(String id, Ramal ramal) {
        return new Autobus(id, "P" + id, ramal, CAPACIDAD_PASAJEROS_BUS);
    }

    @Test
    @DisplayName(
            "1. Debe forzar el avance a 2A, estacionar el segundo bus en 2B y encolar el tercero")
    void testFlujoAvanceForzadoYFilaTandem() {
        // Arrange
        Autobus primerBus = crearAutobusDePrueba("BUS-G1", Ramal.RUTA_53G);
        Autobus segundoBus = crearAutobusDePrueba("BUS-E1", Ramal.RUTA_53E);
        Autobus tercerBus = crearAutobusDePrueba("BUS-G2", Ramal.RUTA_53G);

        // Act: llega el primer bus al andén completamente vacío
        Optional<Anden> resultadoPrimero = gestorAndenTandem.solicitarPosicionTandem(primerBus);

        // Assert: el primer bus debe ser forzado a la Posición Delantera 2A
        assertTrue(
                resultadoPrimero.isPresent(),
                "El primer bus debió recibir posición inmediata en el tándem.");
        assertEquals(
                posicionDelantera2A,
                resultadoPrimero.get(),
                "El primer bus debe ser forzado a la Posición Delantera 2A al llegar el andén"
                    + " vacío.");
        assertTrue(
                posicionDelantera2A.getAutobusesEstacionados().contains(primerBus),
                "La Posición Delantera 2A debe contener físicamente al primer bus.");
        assertTrue(
                posicionTrasera2B.estaVacio(),
                "La Posición Trasera 2B debe permanecer vacía tras la primera asignación.");

        // Act: llega el segundo bus con la 2A ya ocupada
        Optional<Anden> resultadoSegundo = gestorAndenTandem.solicitarPosicionTandem(segundoBus);

        // Assert: el segundo bus debe estacionarse en la Posición Trasera 2B
        assertTrue(
                resultadoSegundo.isPresent(),
                "El segundo bus debió recibir posición inmediata en el tándem.");
        assertEquals(
                posicionTrasera2B,
                resultadoSegundo.get(),
                "El segundo bus debe estacionarse en la Posición Trasera 2B al estar 2A ocupada.");
        assertTrue(
                posicionTrasera2B.getAutobusesEstacionados().contains(segundoBus),
                "La Posición Trasera 2B debe contener físicamente al segundo bus.");

        // Act: llega el tercer bus con ambas posiciones saturadas
        Optional<Anden> resultadoTercero = gestorAndenTandem.solicitarPosicionTandem(tercerBus);

        // Assert: el tercer bus debe quedar retenido en la cola de espera concurrente, sin lanzar
        // excepción
        assertFalse(
                resultadoTercero.isPresent(),
                "El tercer bus no debe recibir posición: el tándem está completamente saturado.");
        assertEquals(
                EstadoOperativo.DESCANSANDO,
                tercerBus.getEstado(),
                "El bus retenido debe quedar en estado DESCANSANDO mientras espera posición.");
        assertEquals(
                1,
                gestorAndenTandem.getCantidadEnEspera(),
                "Debe haber exactamente un bus retenido en la cola de espera del tándem.");
        assertFalse(
                gestorAndenTandem.colaEsperaVacia(),
                "La cola de espera del tándem no debe estar vacía tras la saturación.");
    }

    @Test
    @DisplayName(
            "2. Debe diferenciar el estado operativo segun el ramal: 53-G -> ABORDANDO, 53-E ->"
                + " DESEMBARCANDO")
    void testComportamientoDiferenciadoPorRamal() {
        // Arrange
        Autobus busRamal53G = crearAutobusDePrueba("BUS-G1", Ramal.RUTA_53G);
        Autobus busRamal53E = crearAutobusDePrueba("BUS-E1", Ramal.RUTA_53E);

        // Act: ingresa primero la unidad de la 53-G (flujo bidireccional continuo)
        gestorAndenTandem.solicitarPosicionTandem(busRamal53G);

        // Assert: su estado debe reflejar operación de carga/descarga continua
        assertEquals(
                EstadoOperativo.ABORDANDO,
                busRamal53G.getEstado(),
                "Una unidad de la 53-G debe transicionar a ABORDANDO al ingresar al tándem (flujo"
                    + " bidireccional continuo).");

        // Act: ingresa luego la unidad de la 53-E, que solo desembarca en esta zona
        gestorAndenTandem.solicitarPosicionTandem(busRamal53E);

        // Assert: su estado debe reflejar únicamente la operación de desembarque
        assertEquals(
                EstadoOperativo.DESEMBARCANDO,
                busRamal53E.getEstado(),
                "Una unidad de la 53-E debe transicionar a DESEMBARCANDO al ingresar al tándem"
                    + " (solo desembarca en esta zona).");

        // Assert adicional: ambas unidades quedan físicamente en posiciones distintas del tándem
        assertTrue(
                posicionDelantera2A.getAutobusesEstacionados().contains(busRamal53G),
                "La unidad de la 53-G debe ocupar la Posición Delantera 2A por orden de llegada.");
        assertTrue(
                posicionTrasera2B.getAutobusesEstacionados().contains(busRamal53E),
                "La unidad de la 53-E debe ocupar la Posición Trasera 2B por orden de llegada.");
    }

    @Test
    @DisplayName(
            "3. Debe forzar abordaje directo si hay retraso critico y autorizar descanso si viene"
                + " con tiempo a favor")
    void testEvaluacionTiempoDespacho53E() {
        // Arrange: dos unidades independientes de la 53-E, una retrasada y otra con tiempo a favor
        Autobus busRetrasado = crearAutobusDePrueba("BUS-E-RETRASO", Ramal.RUTA_53E);
        Autobus busConTiempoAFavor = crearAutobusDePrueba("BUS-E-PUNTUAL", Ramal.RUTA_53E);

        // Act: se evalúa la unidad con retraso superior al umbral crítico (15 minutos)
        GestorAndenTandem.DecisionDespacho53E decisionRetraso =
                gestorAndenTandem.evaluarTiempoDespacho(busRetrasado, RETRASO_CRITICO_MINUTOS);

        // Assert: debe forzarse el avance directo al andén de abordaje rápido
        assertEquals(
                GestorAndenTandem.DecisionDespacho53E.FORZADO_ANDEN_ABORDAJE_DIRECTO,
                decisionRetraso,
                "Un retraso de "
                        + RETRASO_CRITICO_MINUTOS
                        + " minutos (> "
                        + GestorAndenTandem.UMBRAL_RETRASO_MINUTOS
                        + ") debe forzar el abordaje directo.");
        assertEquals(
                EstadoOperativo.ABORDANDO,
                busRetrasado.getEstado(),
                "El bus con retraso crítico debe transicionar a ABORDANDO tras la bifurcación.");

        // Act: se evalúa la unidad con desviación negativa (tiempo a favor respecto al horario)
        GestorAndenTandem.DecisionDespacho53E decisionTiempoAFavor =
                gestorAndenTandem.evaluarTiempoDespacho(busConTiempoAFavor, TIEMPO_A_FAVOR_MINUTOS);

        // Assert: debe autorizarse el desvío a la zona de descanso con contraflujo controlado
        assertEquals(
                GestorAndenTandem.DecisionDespacho53E.AUTORIZADO_DESCANSO_CONTRAFLUJO,
                decisionTiempoAFavor,
                "Una desviación de "
                        + TIEMPO_A_FAVOR_MINUTOS
                        + " minutos (tiempo a favor) debe autorizar el desvío a"
                        + " descanso/contraflujo.");
        assertEquals(
                EstadoOperativo.DESCANSANDO,
                busConTiempoAFavor.getEstado(),
                "El bus con tiempo a favor debe transicionar a DESCANSANDO tras la bifurcación.");
    }
}
