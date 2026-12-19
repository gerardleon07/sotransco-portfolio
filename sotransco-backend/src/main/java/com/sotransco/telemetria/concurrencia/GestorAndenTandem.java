package com.sotransco.telemetria.concurrencia;

import com.sotransco.telemetria.modelo.Anden;
import com.sotransco.telemetria.modelo.Autobus;
import com.sotransco.telemetria.modelo.EstadoOperativo;
import com.sotransco.telemetria.modelo.Ramal;

import java.util.Objects;
import java.util.Optional;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Implementa la Regla de Gestión de Andenes en Fila Tipo Tándem
 * (Ramales 53-G y 53-E), descrita en el planteamiento del problema: el
 * Andén Central de la calle interna privada tiene capacidad física para dos
 * autobuses en fila, indexados en dos posiciones lógicas discretas:
 *
 * <ul>
 *   <li><b>Posición Delantera 2A:</b> cercana a la salida del circuito;
 *       siempre debe ocuparse primero para no bloquear el ingreso.</li>
 *   <li><b>Posición Trasera 2B:</b> cercana a la entrada; solo se habilita
 *       una vez que 2A está ocupada.</li>
 * </ul>
 *
 * Adicionalmente, esta clase resuelve la Regla de Bifurcación Condicional
 * por Histórico de Tiempos del ramal 53-E: al finalizar su desembarque, el
 * sistema decide si la unidad puede desviarse a descanso (contraflujo
 * controlado) o si debe forzarse directo al andén de abordaje, según su
 * desviación respecto al horario programado.
 *
 * <h2>Estrategia de concurrencia</h2>
 * Igual que {@link GestorAndenD}, se usa {@link ReentrantLock} para proteger
 * la región crítica de lectura-y-mutación de las dos posiciones (2A/2B), y
 * {@link ConcurrentLinkedQueue} para la retención FIFO de unidades cuando
 * ambas posiciones del tándem están saturadas.
 *
 * @author Asesor de Arquitectura de Software - Proyecto SOTRANSCO RFID
 */
public class GestorAndenTandem {

    /**
     * Umbral crítico de retraso (en minutos) respecto al horario programado,
     * definido en la Regla de Bifurcación Condicional del ramal 53-E
     * (Capítulo I, 1.3.3, Regla 3).
     */
    public static final long UMBRAL_RETRASO_MINUTOS = 15L;

    /**
     * Resultado de la evaluación temporal de despacho para una unidad del
     * ramal 53-E, calculado por {@link #evaluarTiempoDespacho(Autobus, long)}.
     */
    public enum DecisionDespacho53E {

        /**
         * La unidad viene con tiempo a favor (dentro del umbral): se autoriza
         * el desvío al espacio físico de descanso, habilitando el monitoreo
         * del bucle de contraflujo controlado.
         */
        AUTORIZADO_DESCANSO_CONTRAFLUJO,

        /**
         * La unidad supera el umbral crítico de retraso: se fuerza el avance
         * directo hacia el andén 3 de abordaje, sin pasar por el estado de descanso.
         */
        FORZADO_ANDEN_ABORDAJE_DIRECTO
    }

    private final Anden posicionDelantera2A;
    private final Anden posicionTrasera2B;

    /** Cola de espera thread-safe para unidades sin posición disponible en el tándem. */
    private final ConcurrentLinkedQueue<Autobus> colaEsperaTandem;

    /** Lock explícito que protege la región crítica de asignación/liberación de posiciones. */
    private final ReentrantLock lock;

    /**
     * Construye el gestor de concurrencia del Andén Central en fila tándem.
     *
     * @param posicionDelantera2A Instancia lógica de la posición delantera (capacidad = 1).
     * @param posicionTrasera2B   Instancia lógica de la posición trasera (capacidad = 1).
     * @throws IllegalArgumentException si alguna de las posiciones es nula.
     */
    public GestorAndenTandem(Anden posicionDelantera2A, Anden posicionTrasera2B) {
        if (posicionDelantera2A == null || posicionTrasera2B == null) {
            throw new IllegalArgumentException("Ambas posiciones del tándem (2A y 2B) deben ser instancias válidas.");
        }
        this.posicionDelantera2A = posicionDelantera2A;
        this.posicionTrasera2B = posicionTrasera2B;
        this.colaEsperaTandem = new ConcurrentLinkedQueue<>();
        this.lock = new ReentrantLock();
    }

    /**
     * Solicita una posición dentro del Andén Central en fila tándem para una
     * unidad de los ramales 53-G o 53-E.
     *
     * Lógica de negocio (Regla 2 - Algoritmo de Flujo Avanzado):
     * <ol>
     *   <li>Si el andén está completamente vacío, la unidad es forzada a
     *       avanzar hasta la Posición Delantera 2A, liberando la entrada.</li>
     *   <li>Si la 2A ya está ocupada, la unidad se estaciona en la
     *       Posición Trasera 2B.</li>
     *   <li>Si ambas posiciones están llenas, la unidad se retiene en la
     *       cola concurrente en estado {@code DESCANSANDO}.</li>
     * </ol>
     *
     * @param autobus Unidad del ramal 53-G o 53-E que solicita posición.
     * @return la {@link Anden} (posición) asignada de inmediato, o
     *         {@link Optional#empty()} si la unidad quedó retenida en la cola de espera.
     * @throws IllegalArgumentException si el autobús es nulo o no pertenece a un ramal
     *                                   compatible con el circuito tándem (53-G o 53-E).
     */
    public Optional<Anden> solicitarPosicionTandem(Autobus autobus) {
        Objects.requireNonNull(autobus, "No se puede solicitar posición en el tándem para un autobús nulo.");
        validarRamalCompatible(autobus);

        lock.lock();
        try {
            if (!posicionDelantera2A.estaLleno()) {
                // Posición Delantera 2A libre (andén vacío o 2A recién liberada):
                // avance forzado a 2A para no bloquear la entrada del circuito.
                posicionDelantera2A.asignarAutobus(autobus);
                autobus.setEstado(estadoDeIngresoSegunRamal(autobus));
                return Optional.of(posicionDelantera2A);
            }

            if (!posicionTrasera2B.estaLleno()) {
                // 2A ya ocupada: la unidad entrante se estaciona en la Posición Trasera 2B.
                posicionTrasera2B.asignarAutobus(autobus);
                autobus.setEstado(estadoDeIngresoSegunRamal(autobus));
                return Optional.of(posicionTrasera2B);
            }

            // Ambas posiciones ocupadas: se activa el semáforo lógico de espera.
            autobus.setEstado(EstadoOperativo.DESCANSANDO);
            colaEsperaTandem.offer(autobus);
            return Optional.empty();
        } finally {
            lock.unlock();
        }
    }

    /**
     * Libera la posición del tándem ocupada por la unidad indicada y
     * reasigna automáticamente al siguiente autobús en espera (FIFO),
     * respetando la prioridad de la Posición Delantera 2A cuando esta sea
     * la que se libera.
     *
     * @param autobus Unidad que libera su posición actual en el tándem.
     * @return la {@link Anden} (posición) recién liberada.
     * @throws IllegalArgumentException si el autobús es nulo o no se encontraba
     *                                   estacionado en ninguna de las dos posiciones del tándem.
     */
    public Anden liberarPosicionTandem(Autobus autobus) {
        Objects.requireNonNull(autobus, "No se puede liberar la posición de un autobús nulo.");

        lock.lock();
        try {
            Anden posicionLiberada = localizarPosicionDe(autobus);
            posicionLiberada.liberarAutobus(autobus);
            autobus.setEstado(EstadoOperativo.DESPACHADO);

            Autobus siguienteEnCola = colaEsperaTandem.poll();
            if (siguienteEnCola != null) {
                posicionLiberada.asignarAutobus(siguienteEnCola);
                siguienteEnCola.setEstado(estadoDeIngresoSegunRamal(siguienteEnCola));
            }

            return posicionLiberada;
        } finally {
            lock.unlock();
        }
    }

    /**
     * Evalúa la Regla de Bifurcación Condicional por Histórico de Tiempos
     * para una unidad del ramal 53-E, al registrarse el fin de su
     * desembarque en la Posición Trasera 2B.
     *
     * La desviación respecto al horario programado se recibe como parámetro
     * simulado (en un entorno productivo provendría de la comparación entre
     * el timestamp del {@code EventoRFID} y el horario almacenado en la
     * base de datos de telemetría).
     *
     * @param bus                       Unidad del ramal 53-E a evaluar.
     * @param minutosRetrasoRespectoHorario Desviación en minutos respecto al horario
     *                                       programado. Un valor positivo indica retraso;
     *                                       un valor cero o negativo indica que la unidad
     *                                       viene puntual o con tiempo a favor.
     * @return {@link DecisionDespacho53E#AUTORIZADO_DESCANSO_CONTRAFLUJO} si la unidad
     *         viene dentro del umbral permitido, o
     *         {@link DecisionDespacho53E#FORZADO_ANDEN_ABORDAJE_DIRECTO} si supera el
     *         umbral crítico de {@value #UMBRAL_RETRASO_MINUTOS} minutos.
     * @throws IllegalArgumentException si {@code bus} es nulo o no pertenece al ramal 53-E.
     */
    public DecisionDespacho53E evaluarTiempoDespacho(Autobus bus, long minutosRetrasoRespectoHorario) {
        Objects.requireNonNull(bus, "No se puede evaluar el tiempo de despacho de un autobús nulo.");
        if (bus.getRamal() != Ramal.RUTA_53E) {
            throw new IllegalArgumentException(
                    "La evaluación de bifurcación temporal solo aplica al ramal 53-E. Ramal recibido: " + bus.getRamal());
        }

        if (minutosRetrasoRespectoHorario > UMBRAL_RETRASO_MINUTOS) {
            // Retraso crítico: se fuerza el avance directo hacia el andén 3 de abordaje.
            bus.setEstado(EstadoOperativo.ABORDANDO);
            return DecisionDespacho53E.FORZADO_ANDEN_ABORDAJE_DIRECTO;
        }

        // Tiempo a favor o dentro del umbral: se autoriza el desvío a descanso/contraflujo.
        bus.setEstado(EstadoOperativo.DESCANSANDO);
        return DecisionDespacho53E.AUTORIZADO_DESCANSO_CONTRAFLUJO;
    }

    /**
     * Determina el estado operativo que debe asumir una unidad al ingresar
     * físicamente a una posición del tándem, según su ramal: la 53-G opera
     * de forma bidireccional continua (carga/descarga), mientras que la
     * 53-E únicamente desembarca en esta zona.
     *
     * @param autobus Unidad que está siendo posicionada en el tándem.
     * @return {@link EstadoOperativo#ABORDANDO} para la 53-G o
     *         {@link EstadoOperativo#DESEMBARCANDO} para la 53-E.
     */
    private EstadoOperativo estadoDeIngresoSegunRamal(Autobus autobus) {
        return autobus.getRamal() == Ramal.RUTA_53G
                ? EstadoOperativo.ABORDANDO
                : EstadoOperativo.DESEMBARCANDO;
    }

    /**
     * Valida que la unidad pertenezca a uno de los dos ramales autorizados
     * a operar en el Andén Central en fila tándem.
     *
     * @param autobus Unidad a validar.
     * @throws IllegalArgumentException si el ramal del autobús no es 53-G ni 53-E.
     */
    private void validarRamalCompatible(Autobus autobus) {
        if (autobus.getRamal() != Ramal.RUTA_53G && autobus.getRamal() != Ramal.RUTA_53E) {
            throw new IllegalArgumentException(
                    "El Andén Central en fila tándem solo admite unidades de los ramales 53-G o 53-E. Ramal recibido: "
                            + autobus.getRamal());
        }
    }

    /**
     * Determina en cuál de las dos posiciones del tándem se encuentra
     * actualmente estacionada la unidad indicada.
     *
     * @param autobus Unidad a localizar.
     * @return la {@link Anden} (2A o 2B) que contiene la unidad.
     * @throws IllegalArgumentException si la unidad no está estacionada en ninguna de las dos.
     */
    private Anden localizarPosicionDe(Autobus autobus) {
        if (posicionDelantera2A.getAutobusesEstacionados().contains(autobus)) {
            return posicionDelantera2A;
        }
        if (posicionTrasera2B.getAutobusesEstacionados().contains(autobus)) {
            return posicionTrasera2B;
        }
        throw new IllegalArgumentException(
                "La unidad " + autobus.getId() + " no se encuentra estacionada en ninguna posición del Andén Central en tándem.");
    }

    /**
     * @return el número de unidades actualmente retenidas en la cola de espera del tándem.
     */
    public int getCantidadEnEspera() {
        return colaEsperaTandem.size();
    }

    /**
     * @return {@code true} si no hay ninguna unidad retenida en espera de posición.
     */
    public boolean colaEsperaVacia() {
        return colaEsperaTandem.isEmpty();
    }

    /**
     * @return la posición lógica delantera (2A) del Andén Central.
     */
    public Anden getPosicionDelantera2A() {
        return posicionDelantera2A;
    }

    /**
     * @return la posición lógica trasera (2B) del Andén Central.
     */
    public Anden getPosicionTrasera2B() {
        return posicionTrasera2B;
    }

    public List<Autobus> obtenerAutobusesGestionados() {
        lock.lock();
        try {
            List<Autobus> buses = new ArrayList<>();
            buses.addAll(posicionDelantera2A.getAutobusesEstacionados());
            buses.addAll(posicionTrasera2B.getAutobusesEstacionados());
            buses.addAll(colaEsperaTandem);
            return List.copyOf(buses);
        } finally {
            lock.unlock();
        }
    }

    public boolean despacharForzado(Autobus autobus) {
        if (autobus == null) return false;
        lock.lock();
        try {
            if (posicionDelantera2A.getAutobusesEstacionados().contains(autobus)
                    || posicionTrasera2B.getAutobusesEstacionados().contains(autobus)) {
                liberarPosicionTandem(autobus);
                autobus.setEstado(EstadoOperativo.DESPACHADO);
                return true;
            }
            if (colaEsperaTandem.remove(autobus)) {
                autobus.setEstado(EstadoOperativo.DESPACHADO);
                return true;
            }
            return false;
        } finally {
            lock.unlock();
        }
    }
}
