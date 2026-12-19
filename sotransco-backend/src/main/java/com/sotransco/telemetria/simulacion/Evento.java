package com.sotransco.telemetria.simulacion;

import com.sotransco.telemetria.modelo.Autobus;

import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Representa un evento discreto dentro de la línea de tiempo del {@link MotorSED}. Es un contenedor
 * inmutable: una vez construido, ninguno de sus campos puede mutar, lo cual es indispensable para
 * que viaje sin riesgo de condiciones de carrera entre el hilo de escucha serial (paquete {@code
 * rfid}) y el hilo que procesa la {@code PriorityQueue} del motor.
 *
 * <p>Además de los campos originales (tipo, tiempo de ejecución y unidad involucrada), transporta
 * dos campos de telemetría y control adicionales, ambos opcionales en el sentido de negocio (no
 * todo evento los necesita):
 *
 * <ul>
 *   <li>{@code idLector}: identifica el lector físico de origen cuando es relevante distinguirlo
 *       (ej. Lector 7 = Ida / Lector 8 = Regreso, para los ramales 53-C y 53-K). {@code null}
 *       cuando el evento no proviene de, o no requiere distinguir, un lector de exterior.
 *   <li>{@code penalizacionSegundos}: penalización estocástica de tiempo (ej. la maniobra de
 *       reversa del ramal 53-J) que debe sumarse al cálculo del instante de despacho. Su valor por
 *       defecto es {@code 0.0} para todo evento que no la requiera.
 * </ul>
 *
 * Implementa {@link Comparable} por {@code tiempoEjecucion} para que la {@code
 * PriorityQueue<Evento>} del motor mantenga automáticamente el orden cronológico de la Cola de
 * Eventos Futuros (CEF).
 *
 * @author Asesor de Arquitectura de Software - Proyecto SOTRANSCO RFID
 */
public final class Evento implements Comparable<Evento> {

    /** Generador atómico de identificadores únicos, seguro entre múltiples hilos virtuales. */
    private static final AtomicLong CONTADOR_ID = new AtomicLong(0L);

    /** Valor por defecto de penalización para eventos que no la requieren. */
    private static final double SIN_PENALIZACION = 0.0;

    private final long idEvento;
    private final TipoEvento tipo;
    private final double tiempoEjecucion;
    private final Autobus autobusInvolucrado;
    private final String idLector;
    private final double penalizacionSegundos;
    private final DatosImpactoVial datosImpactoVial;

    /**
     * Constructor canónico completo. Los constructores de conveniencia y los métodos de fábrica
     * estáticos delegan siempre aquí, de modo que toda la validación defensiva vive en un único
     * lugar.
     *
     * @param tipo Naturaleza del evento (obligatorio, no nulo).
     * @param tiempoEjecucion Instante virtual de ejecución dentro del reloj de simulación, en
     *     minutos desde t = 0 (obligatorio, no puede ser negativo).
     * @param autobusInvolucrado Unidad de autobús asociada al evento, o {@code null} si el evento
     *     no involucra directamente a una unidad específica.
     * @param idLector Identificador del lector físico de origen (ej. {@code "7"}, {@code "8"}), o
     *     {@code null} si no aplica o no es relevante para este evento.
     * @param penalizacionSegundos Penalización estocástica de tiempo, en segundos, asociada al
     *     evento (ej. maniobra de reversa 53-J). Debe ser mayor o igual a cero.
     * @throws IllegalArgumentException si {@code tipo} es nulo, si {@code tiempoEjecucion} es
     *     negativo, si {@code idLector} es una cadena vacía o en blanco (use {@code null} en su
     *     lugar para "sin lector"), o si {@code penalizacionSegundos} es negativa.
     */
    public Evento(
            TipoEvento tipo,
            double tiempoEjecucion,
            Autobus autobusInvolucrado,
            String idLector,
            double penalizacionSegundos) {
        this(tipo, tiempoEjecucion, autobusInvolucrado, idLector, penalizacionSegundos, null);
    }

    /**
     * Constructor extendido para transportar los datos analíticos sin alterar los usos existentes.
     */
    public Evento(
            TipoEvento tipo,
            double tiempoEjecucion,
            Autobus autobusInvolucrado,
            String idLector,
            double penalizacionSegundos,
            DatosImpactoVial datosImpactoVial) {
        Objects.requireNonNull(tipo, "El tipo de evento no puede ser nulo.");
        if (tiempoEjecucion < 0) {
            throw new IllegalArgumentException(
                    "El tiempo de ejecución del evento no puede ser negativo: " + tiempoEjecucion);
        }
        if (idLector != null && idLector.isBlank()) {
            throw new IllegalArgumentException(
                    "El idLector no puede ser una cadena vacía o en blanco; use null si no"
                        + " aplica.");
        }
        if (penalizacionSegundos < 0) {
            throw new IllegalArgumentException(
                    "La penalización en segundos no puede ser negativa: " + penalizacionSegundos);
        }

        this.idEvento = CONTADOR_ID.incrementAndGet();
        this.tipo = tipo;
        this.tiempoEjecucion = tiempoEjecucion;
        this.autobusInvolucrado = autobusInvolucrado;
        this.idLector = idLector;
        this.penalizacionSegundos = penalizacionSegundos;
        this.datosImpactoVial = datosImpactoVial;
    }

    /**
     * Constructor de conveniencia para el caso más común: un evento con unidad asociada, sin lector
     * específico y sin penalización.
     *
     * @param tipo Naturaleza del evento (no nulo).
     * @param tiempoEjecucion Instante virtual de ejecución (no negativo).
     * @param autobusInvolucrado Unidad de autobús asociada, o {@code null}.
     */
    public Evento(TipoEvento tipo, double tiempoEjecucion, Autobus autobusInvolucrado) {
        this(tipo, tiempoEjecucion, autobusInvolucrado, null, SIN_PENALIZACION);
    }

    /**
     * Constructor de conveniencia para eventos agregados que no involucran una unidad específica
     * (ej. un evento estadístico global).
     *
     * @param tipo Naturaleza del evento (no nulo).
     * @param tiempoEjecucion Instante virtual de ejecución (no negativo).
     */
    public Evento(TipoEvento tipo, double tiempoEjecucion) {
        this(tipo, tiempoEjecucion, null, null, SIN_PENALIZACION);
    }

    /**
     * Método de fábrica para eventos originados en un lector de exterior (Lector 7 = Ida, Lector 8
     * = Regreso), donde distinguir el carril físico de origen es indispensable para {@code
     * GestorRutasPasoGuardado}.
     *
     * @param tipo Naturaleza del evento (no nulo).
     * @param tiempoEjecucion Instante virtual de ejecución (no negativo).
     * @param autobusInvolucrado Unidad de autobús asociada (típicamente 53-C o 53-K).
     * @param idLector Identificador del lector de exterior de origen (no nulo ni en blanco).
     * @return una nueva instancia de {@code Evento} con el lector registrado.
     */
    public static Evento deLectorExterior(
            TipoEvento tipo, double tiempoEjecucion, Autobus autobusInvolucrado, String idLector) {
        Objects.requireNonNull(
                idLector, "El idLector es obligatorio para un evento de lector exterior.");
        return new Evento(tipo, tiempoEjecucion, autobusInvolucrado, idLector, SIN_PENALIZACION);
    }

    /** Crea un evento externo de retraso que conserva el resultado analítico asociado. */
    public static Evento retrasoVialExterno(
            double tiempoEjecucion,
            Autobus autobusInvolucrado,
            String idLector,
            DatosImpactoVial datosImpactoVial) {
        Objects.requireNonNull(
                idLector, "El idLector es obligatorio para un retraso vial externo.");
        Objects.requireNonNull(datosImpactoVial, "Los datos de impacto vial son obligatorios.");
        return new Evento(
                TipoEvento.RETRASO_VIAL_EXTERNO,
                tiempoEjecucion,
                autobusInvolucrado,
                idLector,
                SIN_PENALIZACION,
                datosImpactoVial);
    }

    /**
     * Método de fábrica para eventos de despacho que incorporan la penalización estocástica de
     * tiempo calculada previamente (ej. la maniobra de reversa del ramal 53-J).
     *
     * @param tipo Naturaleza del evento (no nulo).
     * @param tiempoEjecucion Instante virtual de ejecución, ya ajustado con la penalización (no
     *     negativo).
     * @param autobusInvolucrado Unidad de autobús asociada.
     * @param penalizacionSegundos Penalización estocástica aplicada, en segundos (no negativa).
     * @return una nueva instancia de {@code Evento} con la penalización registrada para fines de
     *     trazabilidad.
     */
    public static Evento conPenalizacion(
            TipoEvento tipo,
            double tiempoEjecucion,
            Autobus autobusInvolucrado,
            double penalizacionSegundos) {
        return new Evento(tipo, tiempoEjecucion, autobusInvolucrado, null, penalizacionSegundos);
    }

    /**
     * @return el identificador único e inmutable del evento, asignado en orden de creación.
     */
    public long getIdEvento() {
        return idEvento;
    }

    /**
     * @return el tipo de evento discreto que representa esta instancia.
     */
    public TipoEvento getTipo() {
        return tipo;
    }

    /**
     * @return el instante virtual de ejecución del evento dentro del reloj de simulación.
     */
    public double getTiempoEjecucion() {
        return tiempoEjecucion;
    }

    /**
     * @return un {@link Optional} con la unidad de autobús involucrada en el evento, vacío si el
     *     evento no está asociado a una unidad específica.
     */
    public Optional<Autobus> getAutobusInvolucrado() {
        return Optional.ofNullable(autobusInvolucrado);
    }

    /**
     * @return un {@link Optional} con el identificador del lector físico de origen (ej. {@code "7"}
     *     o {@code "8"}), vacío si el evento no proviene de un lector de exterior o no requiere
     *     distinguirlo.
     */
    public Optional<String> getIdLector() {
        return Optional.ofNullable(idLector);
    }

    public Optional<DatosImpactoVial> getDatosImpactoVial() {
        return Optional.ofNullable(datosImpactoVial);
    }

    /**
     * @return la penalización estocástica de tiempo, en segundos, asociada al evento. Devuelve
     *     {@code 0.0} para todo evento que no la requiera; no se modela como {@code
     *     Optional<Double>} porque el valor neutro (cero) es siempre seguro de sumar sin necesidad
     *     de comprobaciones adicionales por parte del llamador.
     */
    public double getPenalizacionSegundos() {
        return penalizacionSegundos;
    }

    /**
     * @return {@code true} si este evento tiene asociada una penalización estocástica mayor a cero.
     */
    public boolean tienePenalizacion() {
        return penalizacionSegundos > 0.0;
    }

    /**
     * Compara este evento con otro exclusivamente por su {@code tiempoEjecucion}, garantizando que
     * la {@code PriorityQueue<Evento>} del {@link MotorSED} extraiga siempre el evento
     * cronológicamente más próximo primero.
     *
     * @param otro El otro evento a comparar.
     * @return un valor negativo si este evento ocurre antes, positivo si ocurre después, o cero si
     *     ambos comparten el mismo instante de ejecución.
     */
    @Override
    public int compareTo(Evento otro) {
        return Double.compare(this.tiempoEjecucion, otro.tiempoEjecucion);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Evento evento)) return false;
        return idEvento == evento.idEvento;
    }

    @Override
    public int hashCode() {
        return Objects.hash(idEvento);
    }

    @Override
    public String toString() {
        return "Evento{"
                + "idEvento="
                + idEvento
                + ", tipo="
                + tipo
                + ", tiempoEjecucion="
                + tiempoEjecucion
                + ", autobus="
                + (autobusInvolucrado != null ? autobusInvolucrado.getId() : "N/A")
                + ", idLector="
                + (idLector != null ? idLector : "N/A")
                + ", penalizacionSegundos="
                + penalizacionSegundos
                + '}';
    }
}
