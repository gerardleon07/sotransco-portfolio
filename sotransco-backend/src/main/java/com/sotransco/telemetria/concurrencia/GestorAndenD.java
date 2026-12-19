package com.sotransco.telemetria.concurrencia;

import com.sotransco.telemetria.modelo.Anden;
import com.sotransco.telemetria.modelo.Autobus;
import com.sotransco.telemetria.modelo.EstadoOperativo;

import java.util.Objects;
import java.util.Optional;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Implementa la Regla de Concurrencia Dinámica Multi-Andén (Ramal 53-D),
 * descrita en el planteamiento del problema: el ramal 53-D dispone de dos
 * bahías físicas (Andén Izquierdo y Andén Derecho). Cuando ambas están
 * ocupadas, las unidades entrantes deben retenerse en una estructura de
 * espera segura entre hilos hasta que se libere un recurso, simulando un
 * semáforo lógico de exclusión mutua.
 *
 * <h2>Estrategia de concurrencia</h2>
 * <ul>
 *   <li><b>Región crítica ({@link ReentrantLock}):</b> la decisión de
 *       "¿qué andén está libre?" y la mutación de {@link Anden} deben
 *       ejecutarse de forma atómica; de lo contrario, dos hilos virtuales
 *       podrían leer "Izquierdo libre" simultáneamente y asignar la misma
 *       bahía a dos autobuses distintos (condición de carrera clásica).
 *       Se usa {@code ReentrantLock} en vez de {@code synchronized} para
 *       permitir, a futuro, políticas de espera con tiempo límite
 *       ({@code tryLock}) sin cambiar la API.</li>
 *   <li><b>Cola de espera ({@link ConcurrentLinkedQueue}):</b> una vez
 *       dentro de la región crítica y confirmando que ambos andenes están
 *       ocupados, la unidad se encola. La estructura es no bloqueante y
 *       thread-safe por diseño (basada en CAS), apropiada para el patrón
 *       de múltiples hilos virtuales empujando/consultando la cola de
 *       forma concurrente sin necesidad de un lock adicional sobre ella.</li>
 * </ul>
 *
 * @author Asesor de Arquitectura de Software - Proyecto SOTRANSCO RFID
 */
public class GestorAndenD {

    private final Anden andenIzquierdo;
    private final Anden andenDerecho;

    /** Cola de espera thread-safe para unidades del 53-D sin bahía disponible. */
    private final ConcurrentLinkedQueue<Autobus> colaEspera;

    /** Lock explícito que protege la región crítica de asignación/liberación de andenes. */
    private final ReentrantLock lock;

    /**
     * Construye el gestor de concurrencia para el ramal 53-D.
     *
     * @param andenIzquierdo Instancia del andén físico izquierdo (capacidad típica = 1).
     * @param andenDerecho   Instancia del andén físico derecho (capacidad típica = 1).
     * @throws IllegalArgumentException si alguno de los andenes es nulo.
     */
    public GestorAndenD(Anden andenIzquierdo, Anden andenDerecho) {
        if (andenIzquierdo == null || andenDerecho == null) {
            throw new IllegalArgumentException("Ambos andenes (Izquierdo y Derecho) deben ser instancias válidas.");
        }
        this.andenIzquierdo = andenIzquierdo;
        this.andenDerecho = andenDerecho;
        this.colaEspera = new ConcurrentLinkedQueue<>();
        this.lock = new ReentrantLock();
    }

    /**
     * Solicita la asignación de un andén para una unidad del ramal 53-D
     * recién detectada por el Lector RFID de arribo.
     *
     * Lógica de negocio (Regla 1):
     * <ol>
     *   <li>Si el Andén Izquierdo está libre, se asigna de inmediato.</li>
     *   <li>Caso contrario, si el Andén Derecho está libre, se asigna a este.</li>
     *   <li>Si ambos están ocupados, la unidad se retiene en la
     *       {@code ConcurrentLinkedQueue} en estado {@code DESCANSANDO},
     *       a la espera de que {@link #liberarAnden(Autobus)} libere una bahía.</li>
     * </ol>
     *
     * @param autobus Unidad detectada que solicita bahía de desembarque.
     * @return el {@link Anden} asignado de inmediato, o {@link Optional#empty()}
     *         si la unidad quedó retenida en la cola de espera.
     * @throws IllegalArgumentException si {@code autobus} es nulo.
     */
    public Optional<Anden> solicitarAnden(Autobus autobus) {
        Objects.requireNonNull(autobus, "No se puede solicitar andén para un autobús nulo.");

        lock.lock();
        try {
            if (!andenIzquierdo.estaLleno()) {
                andenIzquierdo.asignarAutobus(autobus);
                autobus.setEstado(EstadoOperativo.DESEMBARCANDO);
                return Optional.of(andenIzquierdo);
            }

            if (!andenDerecho.estaLleno()) {
                andenDerecho.asignarAutobus(autobus);
                autobus.setEstado(EstadoOperativo.DESEMBARCANDO);
                return Optional.of(andenDerecho);
            }

            // Ambos andenes ocupados: se activa el semáforo lógico de espera.
            autobus.setEstado(EstadoOperativo.DESCANSANDO);
            colaEspera.offer(autobus);
            return Optional.empty();
        } finally {
            lock.unlock();
        }
    }

    /**
     * Libera el andén ocupado por la unidad indicada (evento de despacho o
     * fin de desembarque) y, de forma automática, reasigna la bahía recién
     * liberada al siguiente autobús en la cola de espera, si existe alguno.
     *
     * @param autobus Unidad que libera su bahía actual.
     * @return el {@link Anden} recién liberado, para que el llamador
     *         (típicamente {@code MotorSED}) pueda registrar la métrica de
     *         tiempo de permanencia.
     * @throws IllegalArgumentException si el autobús es nulo o no se encontraba
     *                                   estacionado en ninguno de los dos andenes del ramal 53-D.
     */
    public Anden liberarAnden(Autobus autobus) {
        Objects.requireNonNull(autobus, "No se puede liberar el andén de un autobús nulo.");

        lock.lock();
        try {
            Anden andenLiberado = localizarAndenDe(autobus);
            andenLiberado.liberarAutobus(autobus);
            autobus.setEstado(EstadoOperativo.DESPACHADO);

            // Reasignación inmediata a la unidad más antigua en espera (FIFO).
            Autobus siguienteEnCola = colaEspera.poll();
            if (siguienteEnCola != null) {
                andenLiberado.asignarAutobus(siguienteEnCola);
                siguienteEnCola.setEstado(EstadoOperativo.DESEMBARCANDO);
            }

            return andenLiberado;
        } finally {
            lock.unlock();
        }
    }

    /**
     * Determina en cuál de los dos andenes gestionados se encuentra
     * actualmente estacionada la unidad indicada.
     *
     * @param autobus Unidad a localizar.
     * @return el {@link Anden} (Izquierdo o Derecho) que contiene la unidad.
     * @throws IllegalArgumentException si la unidad no está estacionada en ninguno de los dos.
     */
    private Anden localizarAndenDe(Autobus autobus) {
        if (andenIzquierdo.getAutobusesEstacionados().contains(autobus)) {
            return andenIzquierdo;
        }
        if (andenDerecho.getAutobusesEstacionados().contains(autobus)) {
            return andenDerecho;
        }
        throw new IllegalArgumentException(
                "La unidad " + autobus.getId() + " no se encuentra estacionada en ningún andén del ramal 53-D.");
    }

    /**
     * @return el número de unidades actualmente retenidas en la cola de espera del semáforo lógico.
     */
    public int getCantidadEnEspera() {
        return colaEspera.size();
    }

    /**
     * @return {@code true} si no hay ninguna unidad retenida en espera de bahía.
     */
    public boolean colaEsperaVacia() {
        return colaEspera.isEmpty();
    }

    public List<Autobus> obtenerAutobusesGestionados() {
        lock.lock();
        try {
            List<Autobus> buses = new ArrayList<>();
            buses.addAll(andenIzquierdo.getAutobusesEstacionados());
            buses.addAll(andenDerecho.getAutobusesEstacionados());
            buses.addAll(colaEspera);
            return List.copyOf(buses);
        } finally {
            lock.unlock();
        }
    }

    public boolean estaEnColaEspera(Autobus autobus) {
        if (autobus == null) return false;
        lock.lock();
        try {
            return colaEspera.contains(autobus);
        } finally {
            lock.unlock();
        }
    }

    public boolean retirarDeColaEspera(Autobus autobus) {
        if (autobus == null) return false;
        lock.lock();
        try {
            boolean retirado = colaEspera.remove(autobus);
            if (retirado) autobus.setEstado(EstadoOperativo.DESPACHADO);
            return retirado;
        } finally {
            lock.unlock();
        }
    }

    public boolean despacharForzado(Autobus autobus) {
        if (autobus == null) return false;
        lock.lock();
        try {
            if (andenIzquierdo.getAutobusesEstacionados().contains(autobus)
                    || andenDerecho.getAutobusesEstacionados().contains(autobus)) {
                liberarAnden(autobus);
                return true;
            }
            if (colaEspera.remove(autobus)) {
                autobus.setEstado(EstadoOperativo.DESPACHADO);
                return true;
            }
            return false;
        } finally {
            lock.unlock();
        }
    }

    /**
     * @return el andén físico izquierdo gestionado por esta instancia.
     */
    public Anden getAndenIzquierdo() {
        return andenIzquierdo;
    }

    /**
     * @return el andén físico derecho gestionado por esta instancia.
     */
    public Anden getAndenDerecho() {
        return andenDerecho;
    }
}
