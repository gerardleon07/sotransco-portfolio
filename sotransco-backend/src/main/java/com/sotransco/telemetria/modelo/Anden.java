package com.sotransco.telemetria.modelo;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Representa una bahía física de andén dentro de la Terminal Sedas de Occidente (ej. Andén
 * Izquierdo/Derecho de la 53-D, o el Andén Central en fila tipo tándem compartido por 53-G y 53-E).
 *
 * <p>Esta clase modela únicamente la estructura de datos y sus invariantes (capacidad física, lista
 * de unidades estacionadas). El arbitraje de concurrencia y exclusión mutua entre hilos (semáforos
 * virtuales, locks) se delega intencionalmente al paquete {@code concurrencia}, manteniendo esta
 * clase como un modelo de dominio simple y cohesivo (Single Responsibility Principle).
 *
 * @author Asesor de Arquitectura de Software - Proyecto SOTRANSCO RFID
 */
public class Anden {

    private final String codigo;
    private final int capacidadMaxima;
    private final List<Autobus> autobusesEstacionados;

    /**
     * Construye un nuevo andén identificado por un código único.
     *
     * @param codigo Código o nombre identificador del andén (ej. "ANDEN_IZQUIERDO_53D",
     *     "ANDEN_CENTRAL_2A_2B").
     * @param capacidadMaxima Número máximo de unidades que pueden estacionarse simultáneamente en
     *     esta bahía (ej. 1 para andenes simples, 2 para el Andén Central en fila tándem).
     * @throws IllegalArgumentException si {@code codigo} es nulo/vacío o si {@code capacidadMaxima}
     *     no es positiva.
     */
    public Anden(String codigo, int capacidadMaxima) {
        if (codigo == null || codigo.isBlank()) {
            throw new IllegalArgumentException("El código del andén no puede ser nulo o vacío.");
        }
        if (capacidadMaxima <= 0) {
            throw new IllegalArgumentException(
                    "La capacidad máxima del andén debe ser mayor a cero.");
        }

        this.codigo = codigo;
        this.capacidadMaxima = capacidadMaxima;
        this.autobusesEstacionados = new ArrayList<>(capacidadMaxima);
    }

    /**
     * @return el código identificador del andén.
     */
    public String getCodigo() {
        return codigo;
    }

    /**
     * @return la capacidad máxima de unidades que soporta esta bahía.
     */
    public int getCapacidadMaxima() {
        return capacidadMaxima;
    }

    /**
     * Devuelve una vista de solo lectura de las unidades actualmente estacionadas en el andén,
     * preservando el orden de llegada (relevante para la Posición Delantera 2A / Trasera 2B del
     * andén en tándem).
     *
     * @return lista inmutable de autobuses estacionados.
     */
    public synchronized List<Autobus> getAutobusesEstacionados() {
        return List.copyOf(autobusesEstacionados);
    }

    /**
     * @return el número de unidades actualmente estacionadas en el andén.
     */
    public synchronized int getOcupacionActual() {
        return autobusesEstacionados.size();
    }

    /**
     * @return {@code true} si el andén no tiene ninguna unidad estacionada.
     */
    public synchronized boolean estaVacio() {
        return autobusesEstacionados.isEmpty();
    }

    /**
     * @return {@code true} si el andén alcanzó su capacidad máxima y no puede recibir unidades
     *     adicionales.
     */
    public synchronized boolean estaLleno() {
        return autobusesEstacionados.size() >= capacidadMaxima;
    }

    /**
     * Asigna una unidad a la bahía, respetando la capacidad máxima física. Este método es de bajo
     * nivel: la decisión de A QUÉ andén enviar la unidad (y la exclusión mutua entre hilos
     * concurrentes) corresponde a las clases del paquete {@code concurrencia} (ej. GestorAndenD,
     * GestorAndenTandem), que deben invocar este método ya dentro de una región crítica
     * sincronizada.
     *
     * @param autobus Unidad a estacionar (no nula).
     * @throws IllegalArgumentException si el autobús es nulo o ya está estacionado en este andén.
     * @throws IllegalStateException si el andén ya alcanzó su capacidad máxima.
     */
    public synchronized void asignarAutobus(Autobus autobus) {
        if (autobus == null) {
            throw new IllegalArgumentException("No se puede asignar un autobús nulo al andén.");
        }
        if (estaLleno()) {
            throw new IllegalStateException(
                    "El andén '"
                            + codigo
                            + "' alcanzó su capacidad máxima ("
                            + capacidadMaxima
                            + ") y no admite más unidades.");
        }
        if (autobusesEstacionados.contains(autobus)) {
            throw new IllegalArgumentException(
                    "La unidad "
                            + autobus.getId()
                            + " ya se encuentra estacionada en el andén '"
                            + codigo
                            + "'.");
        }
        autobusesEstacionados.add(autobus);
    }

    /**
     * Libera (retira) una unidad previamente estacionada en el andén, típicamente al procesarse un
     * evento de DESPACHADO.
     *
     * @param autobus Unidad a liberar (no nula).
     * @throws IllegalArgumentException si el autobús es nulo o no se encuentra estacionado en este
     *     andén.
     */
    public synchronized void liberarAutobus(Autobus autobus) {
        if (autobus == null) {
            throw new IllegalArgumentException("No se puede liberar un autobús nulo del andén.");
        }
        if (!autobusesEstacionados.remove(autobus)) {
            throw new IllegalArgumentException(
                    "La unidad "
                            + autobus.getId()
                            + " no se encuentra estacionada en el andén '"
                            + codigo
                            + "'.");
        }
    }

    /**
     * Obtiene la unidad estacionada en una posición específica dentro de la bahía (útil para
     * andenes en fila tipo tándem: índice 0 = Posición Delantera 2A, índice 1 = Posición Trasera
     * 2B).
     *
     * @param posicion Índice de la posición dentro del andén (0-based).
     * @return el autobús estacionado en esa posición.
     * @throws IndexOutOfBoundsException si la posición no tiene una unidad asignada.
     */
    public Autobus getAutobusEnPosicion(int posicion) {
        if (posicion < 0 || posicion >= autobusesEstacionados.size()) {
            throw new IndexOutOfBoundsException(
                    "No existe una unidad estacionada en la posición "
                            + posicion
                            + " del andén '"
                            + codigo
                            + "'.");
        }
        return autobusesEstacionados.get(posicion);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Anden anden)) return false;
        return codigo.equals(anden.codigo);
    }

    @Override
    public int hashCode() {
        return Objects.hash(codigo);
    }

    @Override
    public String toString() {
        return "Anden{"
                + "codigo='"
                + codigo
                + '\''
                + ", ocupacion="
                + autobusesEstacionados.size()
                + "/"
                + capacidadMaxima
                + '}';
    }
}
