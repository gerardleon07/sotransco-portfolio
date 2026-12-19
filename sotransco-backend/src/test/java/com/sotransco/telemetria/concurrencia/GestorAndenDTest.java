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
 * Suite de pruebas unitarias para {@link GestorAndenD}, que valida la Regla de Concurrencia
 * Dinámica Multi-Andén del ramal 53-D: asignación Izquierdo → Derecho, retención en cola ante
 * saturación, y reasignación FIFO tras la liberación de una bahía.
 *
 * <p>Cada prueba reconstruye el gestor y los andenes desde cero en {@link #configurarEscenario()}
 * (ejecutado antes de cada {@code @Test}) para garantizar aislamiento total entre casos y evitar
 * que el estado mutable de una prueba contamine a la siguiente.
 *
 * @author Asesor de Arquitectura de Software - Proyecto SOTRANSCO RFID
 */
public class GestorAndenDTest {

    private static final int CAPACIDAD_ESTANDAR = 1;
    private static final int CAPACIDAD_PASAJEROS_BUS = 40;

    private Anden andenIzquierdo;
    private Anden andenDerecho;
    private GestorAndenD gestorAndenD;

    /**
     * Reconstruye un escenario limpio del ramal 53-D antes de cada prueba: dos andenes vacíos
     * (capacidad = 1 unidad cada uno) y su gestor de concurrencia recién instanciado.
     */
    @BeforeEach
    void configurarEscenario() {
        andenIzquierdo = new Anden("ANDEN_IZQUIERDO_53D", CAPACIDAD_ESTANDAR);
        andenDerecho = new Anden("ANDEN_DERECHO_53D", CAPACIDAD_ESTANDAR);
        gestorAndenD = new GestorAndenD(andenIzquierdo, andenDerecho);
    }

    /**
     * Construye una unidad de prueba del ramal 53-D con un identificador único, evitando duplicar
     * lógica de creación en cada método de prueba.
     *
     * @param id Identificador único de la unidad simulada (ej. "BUS-01").
     * @return una nueva instancia de {@link Autobus} lista para pruebas.
     */
    private Autobus crearAutobusDePrueba(String id) {
        return new Autobus(id, "P" + id, Ramal.RUTA_53D, CAPACIDAD_PASAJEROS_BUS);
    }

    @Test
    @DisplayName("1. Debe asignar el primer bus al Andén Izquierdo y el segundo al Andén Derecho")
    void testAsignacionInicialYMultiAnden() {
        // Arrange
        Autobus primerBus = crearAutobusDePrueba("BUS-01");
        Autobus segundoBus = crearAutobusDePrueba("BUS-02");

        // Act: llega el primer bus
        Optional<Anden> resultadoPrimero = gestorAndenD.solicitarAnden(primerBus);

        // Assert: el primer bus debe quedar en el Andén Izquierdo
        assertTrue(
                resultadoPrimero.isPresent(),
                "El primer bus debió recibir asignación inmediata de andén.");
        assertEquals(
                andenIzquierdo,
                resultadoPrimero.get(),
                "El primer bus debe asignarse al Andén Izquierdo por prioridad de disponibilidad.");
        assertEquals(
                EstadoOperativo.DESEMBARCANDO,
                primerBus.getEstado(),
                "El bus asignado debe transicionar a estado DESEMBARCANDO.");
        assertTrue(
                andenIzquierdo.getAutobusesEstacionados().contains(primerBus),
                "El Andén Izquierdo debe contener físicamente al primer bus.");

        // Act: llega el segundo bus inmediatamente después
        Optional<Anden> resultadoSegundo = gestorAndenD.solicitarAnden(segundoBus);

        // Assert: el segundo bus debe quedar en el Andén Derecho por disponibilidad
        assertTrue(
                resultadoSegundo.isPresent(),
                "El segundo bus debió recibir asignación inmediata de andén.");
        assertEquals(
                andenDerecho,
                resultadoSegundo.get(),
                "El segundo bus debe asignarse al Andén Derecho al estar el Izquierdo ya ocupado.");
        assertEquals(
                EstadoOperativo.DESEMBARCANDO,
                segundoBus.getEstado(),
                "El segundo bus asignado también debe transicionar a DESEMBARCANDO.");
        assertTrue(
                andenDerecho.getAutobusesEstacionados().contains(segundoBus),
                "El Andén Derecho debe contener físicamente al segundo bus.");

        // Assert: no debe haberse activado la cola de espera en este escenario
        assertTrue(
                gestorAndenD.colaEsperaVacia(),
                "La cola de espera debe permanecer vacía: ambos andenes tenían capacidad"
                    + " disponible.");
    }

    @Test
    @DisplayName(
            "2. Debe saturar ambos andenes y retener el tercer bus en la cola de espera sin fallar")
    void testSaturacionYColaEspera() {
        // Arrange: tres unidades llegando en sucesión rápida (simulando concurrencia)
        Autobus busUno = crearAutobusDePrueba("BUS-01");
        Autobus busDos = crearAutobusDePrueba("BUS-02");
        Autobus busTres = crearAutobusDePrueba("BUS-03");

        // Act
        Optional<Anden> asignacionUno = gestorAndenD.solicitarAnden(busUno);
        Optional<Anden> asignacionDos = gestorAndenD.solicitarAnden(busDos);
        Optional<Anden> asignacionTres = gestorAndenD.solicitarAnden(busTres);

        // Assert: los dos primeros ocupan ambos andenes físicos
        assertTrue(asignacionUno.isPresent(), "El primer bus debe obtener andén de inmediato.");
        assertTrue(asignacionDos.isPresent(), "El segundo bus debe obtener andén de inmediato.");
        assertTrue(
                andenIzquierdo.estaLleno(),
                "El Andén Izquierdo debe quedar lleno tras la primera asignación.");
        assertTrue(
                andenDerecho.estaLleno(),
                "El Andén Derecho debe quedar lleno tras la segunda asignación.");

        // Assert: el tercer bus NO recibe andén y el sistema no lanza excepción (no "tumba el
        // sistema")
        assertFalse(
                asignacionTres.isPresent(),
                "El tercer bus no debe recibir andén: ambas bahías están saturadas.");
        assertEquals(
                EstadoOperativo.DESCANSANDO,
                busTres.getEstado(),
                "El bus retenido debe quedar en estado DESCANSANDO mientras espera bahía.");

        // Assert: el tercer bus queda correctamente retenido en la cola dinámica
        assertEquals(
                1,
                gestorAndenD.getCantidadEnEspera(),
                "Debe haber exactamente un bus retenido en la cola de espera.");
        assertFalse(
                gestorAndenD.colaEsperaVacia(),
                "La cola de espera no debe estar vacía tras la saturación de ambos andenes.");

        // Assert: la integridad física de los andenes no fue alterada por el tercer intento
        assertEquals(
                1,
                andenIzquierdo.getOcupacionActual(),
                "El Andén Izquierdo no debe recibir una tercera unidad.");
        assertEquals(
                1,
                andenDerecho.getOcupacionActual(),
                "El Andén Derecho no debe recibir una tercera unidad.");
    }

    @Test
    @DisplayName(
            "3. Debe liberar el andén y reasignar automáticamente al bus en espera respetando el"
                + " orden FIFO")
    void testLiberacionYReasignacionFIFO() {
        // Arrange: se saturan ambos andenes y se agrega un tercer bus a la cola de espera
        Autobus busUno = crearAutobusDePrueba("BUS-01");
        Autobus busDos = crearAutobusDePrueba("BUS-02");
        Autobus busTresEnEspera = crearAutobusDePrueba("BUS-03");

        gestorAndenD.solicitarAnden(busUno);
        gestorAndenD.solicitarAnden(busDos);
        Optional<Anden> asignacionEnEspera = gestorAndenD.solicitarAnden(busTresEnEspera);

        // Verificación previa del escenario base antes de liberar
        assertFalse(
                asignacionEnEspera.isPresent(),
                "Precondición: el tercer bus debe iniciar retenido en la cola de espera.");
        assertEquals(
                1,
                gestorAndenD.getCantidadEnEspera(),
                "Precondición: debe existir exactamente un bus en espera antes de liberar.");

        // Act: se libera el Andén Izquierdo ocupado por el primer bus
        Anden andenLiberado = gestorAndenD.liberarAnden(busUno);

        // Assert: el andén liberado corresponde al que ocupaba el primer bus
        assertEquals(
                andenIzquierdo,
                andenLiberado,
                "El andén liberado debe ser el mismo que ocupaba originalmente el primer bus.");
        assertEquals(
                EstadoOperativo.DESPACHADO,
                busUno.getEstado(),
                "El bus liberado debe transicionar a estado DESPACHADO.");
        assertFalse(
                andenIzquierdo.getAutobusesEstacionados().contains(busUno),
                "El primer bus ya no debe figurar físicamente en el Andén Izquierdo.");

        // Assert: la reasignación automática FIFO tomó al bus en espera y lo colocó en la bahía
        // liberada
        assertTrue(
                andenIzquierdo.getAutobusesEstacionados().contains(busTresEnEspera),
                "El bus que esperaba en cola debe ocupar ahora el Andén Izquierdo recién"
                    + " liberado.");
        assertEquals(
                EstadoOperativo.DESEMBARCANDO,
                busTresEnEspera.getEstado(),
                "El bus reasignado debe transicionar a DESEMBARCANDO al ocupar la bahía.");

        // Assert: la cola de espera debe quedar vacía tras la reasignación
        assertTrue(
                gestorAndenD.colaEsperaVacia(),
                "La cola de espera debe quedar vacía tras reasignar al único bus retenido.");
        assertEquals(
                0,
                gestorAndenD.getCantidadEnEspera(),
                "El conteo de unidades en espera debe ser cero tras la reasignación FIFO.");

        // Assert: el Andén Derecho permanece intacto con el segundo bus, sin verse afectado por la
        // liberación del Izquierdo
        assertTrue(
                andenDerecho.getAutobusesEstacionados().contains(busDos),
                "El segundo bus debe permanecer sin cambios en el Andén Derecho.");
        assertTrue(
                andenIzquierdo.estaLleno(),
                "El Andén Izquierdo debe volver a quedar lleno tras la reasignación FIFO.");
    }
}
