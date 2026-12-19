package com.sotransco.telemetria.modelo;

import java.util.Objects;

/**
 * Representa una unidad de autobús operada por SOTRANSCO S.A. DE C.V.
 *
 * <p>Esta clase encapsula el estado físico y operativo de la unidad (identificación, capacidad,
 * ramal asociado y estado dentro del ciclo de eventos discretos) y es el objeto de datos principal
 * que viaja entre las capas de {@code rfid}, {@code concurrencia} y {@code simulacion}.
 *
 * @author Asesor de Arquitectura de Software - Proyecto SOTRANSCO RFID
 */
public class Autobus {

    private final String id;
    private String placa;
    private Ramal ramal;
    private int capacidad;
    private int pasajerosABordo;
    private volatile EstadoOperativo estado;

    /**
     * Construye una nueva unidad de autobús en estado inicial EN_CAMINO y sin pasajeros a bordo.
     *
     * @param id Identificador único e inmutable de la unidad (ej. tag RFID o código interno).
     * @param placa Placa vehicular de la unidad.
     * @param ramal Ramal de la Ruta 53 al que pertenece la unidad.
     * @param capacidad Capacidad máxima de pasajeros de la unidad (debe ser mayor a cero).
     * @throws IllegalArgumentException si {@code id} o {@code placa} son nulos/vacíos, si {@code
     *     ramal} es nulo, o si {@code capacidad} no es positiva.
     */
    public Autobus(String id, String placa, Ramal ramal, int capacidad) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("El ID del autobús no puede ser nulo o vacío.");
        }
        if (placa == null || placa.isBlank()) {
            throw new IllegalArgumentException("La placa del autobús no puede ser nula o vacía.");
        }
        if (ramal == null) {
            throw new IllegalArgumentException("El autobús debe tener un ramal asignado.");
        }
        if (capacidad <= 0) {
            throw new IllegalArgumentException("La capacidad del autobús debe ser mayor a cero.");
        }

        this.id = id;
        this.placa = placa;
        this.ramal = ramal;
        this.capacidad = capacidad;
        this.pasajerosABordo = 0;
        this.estado = EstadoOperativo.EN_CAMINO;
    }

    /**
     * @return el identificador único e inmutable de la unidad.
     */
    public String getId() {
        return id;
    }

    /**
     * @return la placa vehicular de la unidad.
     */
    public String getPlaca() {
        return placa;
    }

    /**
     * Actualiza la placa vehicular de la unidad.
     *
     * @param placa Nueva placa (no nula ni vacía).
     * @throws IllegalArgumentException si la placa es nula o vacía.
     */
    public void setPlaca(String placa) {
        if (placa == null || placa.isBlank()) {
            throw new IllegalArgumentException("La placa del autobús no puede ser nula o vacía.");
        }
        this.placa = placa;
    }

    /**
     * @return el ramal de la Ruta 53 al que pertenece la unidad.
     */
    public Ramal getRamal() {
        return ramal;
    }

    /**
     * Reasigna el ramal operativo de la unidad.
     *
     * @param ramal Nuevo ramal (no nulo).
     * @throws IllegalArgumentException si el ramal es nulo.
     */
    public void setRamal(Ramal ramal) {
        if (ramal == null) {
            throw new IllegalArgumentException("El ramal no puede ser nulo.");
        }
        this.ramal = ramal;
    }

    /**
     * @return la capacidad máxima de pasajeros de la unidad.
     */
    public int getCapacidad() {
        return capacidad;
    }

    /**
     * Actualiza la capacidad máxima de la unidad.
     *
     * @param capacidad Nueva capacidad (debe ser mayor a cero y no menor a los pasajeros actuales).
     * @throws IllegalArgumentException si la capacidad no es positiva o es inferior a la ocupación
     *     actual.
     */
    public void setCapacidad(int capacidad) {
        if (capacidad <= 0) {
            throw new IllegalArgumentException("La capacidad del autobús debe ser mayor a cero.");
        }
        if (capacidad < pasajerosABordo) {
            throw new IllegalArgumentException(
                    "La nueva capacidad ("
                            + capacidad
                            + ") no puede ser menor a los pasajeros a bordo ("
                            + pasajerosABordo
                            + ").");
        }
        this.capacidad = capacidad;
    }

    /**
     * @return el número actual de pasajeros a bordo de la unidad.
     */
    public int getPasajerosABordo() {
        return pasajerosABordo;
    }

    /**
     * Establece directamente el número de pasajeros a bordo.
     *
     * @param pasajerosABordo Cantidad de pasajeros (entre 0 y la capacidad máxima).
     * @throws IllegalArgumentException si el valor es negativo o excede la capacidad.
     */
    public void setPasajerosABordo(int pasajerosABordo) {
        if (pasajerosABordo < 0) {
            throw new IllegalArgumentException("Los pasajeros a bordo no pueden ser negativos.");
        }
        if (pasajerosABordo > capacidad) {
            throw new IllegalArgumentException(
                    "Los pasajeros a bordo ("
                            + pasajerosABordo
                            + ") exceden la capacidad ("
                            + capacidad
                            + ").");
        }
        this.pasajerosABordo = pasajerosABordo;
    }

    /**
     * Registra el abordaje incremental de uno o más pasajeros, respetando el límite de capacidad
     * física de la unidad. Utilizado por el motor SED al procesar eventos de tipo ABORDAJE.
     *
     * @param cantidad Número de pasajeros a sumar (debe ser positivo).
     * @throws IllegalArgumentException si la cantidad no es positiva.
     * @throws IllegalStateException si el abordaje excede la capacidad disponible.
     */
    public void abordarPasajeros(int cantidad) {
        if (cantidad <= 0) {
            throw new IllegalArgumentException(
                    "La cantidad de pasajeros a abordar debe ser positiva.");
        }
        if (pasajerosABordo + cantidad > capacidad) {
            throw new IllegalStateException(
                    "No es posible abordar "
                            + cantidad
                            + " pasajero(s): capacidad disponible insuficiente en unidad "
                            + id
                            + ".");
        }
        this.pasajerosABordo += cantidad;
    }

    /**
     * Registra el desembarque de uno o más pasajeros. Utilizado por el motor SED al procesar
     * eventos de tipo DESEMBARQUE.
     *
     * @param cantidad Número de pasajeros a restar (debe ser positivo).
     * @throws IllegalArgumentException si la cantidad no es positiva.
     * @throws IllegalStateException si se intenta desembarcar más pasajeros de los que hay a bordo.
     */
    public void desembarcarPasajeros(int cantidad) {
        if (cantidad <= 0) {
            throw new IllegalArgumentException(
                    "La cantidad de pasajeros a desembarcar debe ser positiva.");
        }
        if (cantidad > pasajerosABordo) {
            throw new IllegalStateException(
                    "No es posible desembarcar "
                            + cantidad
                            + " pasajero(s): la unidad "
                            + id
                            + " solo tiene "
                            + pasajerosABordo
                            + " a bordo.");
        }
        this.pasajerosABordo -= cantidad;
    }

    /**
     * @return el estado operativo actual de la unidad dentro del ciclo de eventos.
     */
    public EstadoOperativo getEstado() {
        return estado;
    }

    /**
     * Actualiza el estado operativo de la unidad. Esta transición es típicamente disparada por el
     * {@code MotorSED} al procesar una trama RFID o al vencer un temporizador de simulación.
     *
     * @param estado Nuevo estado operativo (no nulo).
     * @throws IllegalArgumentException si el estado es nulo.
     */
    public void setEstado(EstadoOperativo estado) {
        if (estado == null) {
            throw new IllegalArgumentException("El estado operativo no puede ser nulo.");
        }
        this.estado = estado;
    }

    /**
     * @return {@code true} si la unidad tiene capacidad disponible para al menos un pasajero más.
     */
    public boolean tieneCapacidadDisponible() {
        return pasajerosABordo < capacidad;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Autobus autobus)) return false;
        return id.equals(autobus.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }

    @Override
    public String toString() {
        return "Autobus{"
                + "id='"
                + id
                + '\''
                + ", placa='"
                + placa
                + '\''
                + ", ramal="
                + ramal.getCodigo()
                + ", pasajerosABordo="
                + pasajerosABordo
                + "/"
                + capacidad
                + ", estado="
                + estado
                + '}';
    }
}
