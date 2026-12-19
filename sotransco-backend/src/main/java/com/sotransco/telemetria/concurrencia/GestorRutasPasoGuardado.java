package com.sotransco.telemetria.concurrencia;

import com.sotransco.telemetria.modelo.Anden;
import com.sotransco.telemetria.modelo.Autobus;
import com.sotransco.telemetria.modelo.Ramal;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.DoubleAdder;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Gestiona la lógica de concurrencia y control de tiempos de los ramales "de paso y guardado" que
 * no encajan en los patrones de multi-andén dinámico (53-D) ni de fila tándem (53-G/53-E):
 *
 * <ul>
 *   <li><b>Zona de Parqueo compartida (53-A, 53-J, 53-E):</b> control de capacidad física mediante
 *       un semáforo virtual — mientras la zona esté llena, ninguna unidad de estos tres ramales
 *       puede ingresar a esperar su turno.
 *   <li><b>53-A:</b> desembarca y espera turno en la zona de parqueo; al ser llamada, libera su
 *       cupo de parqueo y avanza a su andén exclusivo <i>únicamente a abordar</i>. Se mide el
 *       abordaje neto (ingreso a andén → despacho) y se diagnostica con {@link
 *       EvaluacionPermanenciaAnden}.
 *   <li><b>53-J y 53-D:</b> ambas ejecutan la misma maniobra crítica de retroceso al salir de sus
 *       posiciones hacia la vía pública, por lo que comparten la misma penalización estocástica de
 *       tiempo. La 53-J además comparte físicamente la zona de parqueo con la 53-A para su
 *       desembarque, y aborda en un andén contiguo al de la 53-D.
 *   <li><b>53-C y 53-K:</b> interfaz vial pública bidireccional sobre la Calle a Nahulingo, con
 *       bloqueo de carril y acumulación de segundos de obstrucción vial.
 * </ul>
 *
 * <h2>Estrategia de concurrencia</h2>
 *
 * <ul>
 *   <li><b>{@link Semaphore} para capacidad de parqueo:</b> se eligió {@code Semaphore} en vez de,
 *       por ejemplo, comparar el tamaño de una colección contra un límite bajo lock, porque bajo
 *       Java 21 sus operaciones de bloqueo ({@code acquire()}) están basadas en {@code
 *       java.util.concurrent} y no en monitores {@code synchronized}; esto significa que un hilo
 *       virtual que se bloquea esperando un permiso <b>se desmonta</b> de su hilo de plataforma
 *       (carrier thread) en vez de "clavarlo" (fenómeno conocido como <i>thread pinning</i>), que
 *       sí ocurriría con bloques {@code synchronized}. Es la estructura correcta para modelar un
 *       recurso físico limitado (slots de parqueo) bajo un modelo de cientos de hilos virtuales
 *       esperando concurrentemente.
 *   <li><b>{@link ReentrantLock} para andenes:</b> protege la asignación y liberación del andén
 *       exclusivo 53-A y el bloqueo/liberación de carriles viales, igual que en {@link
 *       GestorAndenD} y {@link GestorAndenTandem}.
 *   <li><b>{@link DoubleAdder} para obstrucción vial:</b> acumulador optimizado para sumas
 *       concurrentes de alta frecuencia con menor contención que un {@code AtomicLong} bajo
 *       actualizaciones intensivas.
 * </ul>
 *
 * @author Asesor de Arquitectura de Software - Proyecto SOTRANSCO RFID
 */
public class GestorRutasPasoGuardado {

    // ============================================================
    //  CONSTANTES DE CONFIGURACIÓN
    // ============================================================

    /**
     * Duración mínima aceptable (minutos) del abordaje neto de una unidad 53-A en su andén
     * exclusivo.
     */
    public static final double TIEMPO_ABORDAJE_MINIMO_MINUTOS = 1.0;

    /**
     * Duración máxima aceptable (minutos) del abordaje neto de una unidad 53-A en su andén
     * exclusivo.
     */
    public static final double TIEMPO_ABORDAJE_MAXIMO_MINUTOS = 5.0;

    /**
     * Penalización fija (segundos) inherente a la maniobra de reversa al salir de la terminal
     * (ramales 53-J y 53-D), independiente de la densidad.
     */
    public static final double PENALIZACION_BASE_REVERSA_SEGUNDOS = 8.0;

    /**
     * Segundos adicionales de penalización por cada unidad de densidad de tráfico en el pasillo
     * común.
     */
    public static final double FACTOR_PENALIZACION_POR_DENSIDAD_SEGUNDOS = 3.5;

    /**
     * Límite superior (exclusivo) del componente aleatorio de la penalización de reversa, en
     * segundos.
     */
    public static final double RANGO_ALEATORIO_MAXIMO_SEGUNDOS = 12.0;

    /** Identificador del lector RFID físico asociado al sentido de Ida (Calle a Nahulingo). */
    public static final int ID_LECTOR_SENTIDO_IDA = 7;

    /** Identificador del lector RFID físico asociado al sentido de Regreso (Calle a Nahulingo). */
    public static final int ID_LECTOR_SENTIDO_REGRESO = 8;

    /** Descripción de dónde desembarca la 53-J, para trazabilidad en bitácoras de telemetría. */
    public static final String UBICACION_DESEMBARQUE_53J = "Zona de Parqueo (compartida con 53-A)";

    /** Descripción de dónde aborda la 53-J, para trazabilidad en bitácoras de telemetría. */
    public static final String UBICACION_ABORDAJE_53J = "Andén contiguo al de la 53-D";

    /**
     * Representa cada uno de los dos carriles de circulación de la Calle a Nahulingo afectados por
     * las paradas en vía pública de los ramales 53-C y 53-K.
     */
    public enum CarrilVial {

        /** Acera perimetral de la terminal (sentido de salida hacia la periferia). */
        IDA,

        /** Acera opuesta (sentido de retorno hacia la terminal). */
        REGRESO
    }

    /**
     * Resultado del diagnóstico operativo del abordaje neto de una unidad del ramal 53-A en su
     * andén exclusivo, calculado como el delta entre el instante de ingreso (tras ser llamada desde
     * parqueo) y el instante de despacho.
     */
    public enum EvaluacionPermanenciaAnden {

        /** El abordaje se completó dentro del rango operativo esperado. */
        DENTRO_DE_RANGO,

        /**
         * El abordaje fue más corto de lo esperado: posible carga incompleta o anomalía de lectura.
         */
        ANOMALIA_ABORDAJE_INSUFICIENTE,

        /**
         * El abordaje excedió el máximo esperado: la unidad obstruyó el andén por exceso de carga o
         * demora.
         */
        ANOMALIA_OBSTRUCCION_POR_CARGA
    }

    // ============================================================
    //  ESTADO: ZONA DE PARQUEO COMPARTIDA (53-A / 53-J / 53-E)
    // ============================================================

    /**
     * Semáforo virtual que limita cuántas unidades pueden esperar simultáneamente en la zona de
     * parqueo.
     */
    private final Semaphore semaforoZonaParqueo;

    /**
     * Registro de qué unidades ocupan actualmente un cupo de parqueo, para validar liberaciones
     * correctas.
     */
    private final Set<String> busesEnZonaParqueo;

    private final Map<String, Autobus> autobusesPorIdEnZonaParqueo;

    /**
     * Orden de llegada (FIFO) de las unidades 53-A que esperan ser llamadas a su andén exclusivo.
     */
    private final ConcurrentLinkedQueue<Autobus> colaLlamadoAndenExclusivo53A;

    // ============================================================
    //  ESTADO: RUTA 53-A (ANDÉN EXCLUSIVO — ABORDAJE NETO)
    // ============================================================

    private final Anden andenExclusivo53A;
    private final Map<String, Double> horaIngresoAbordajePorBus;
    private final ReentrantLock lockAnden53A;

    // ============================================================
    //  ESTADO: RUTAS 53-C / 53-K (INTERFAZ VIAL BIDIRECCIONAL)
    // ============================================================

    private final Map<CarrilVial, Boolean> carrilBloqueado;
    private final Map<CarrilVial, Double> tiempoInicioBloqueoCarril;
    private final DoubleAdder segundosAcumuladosObstruccion;
    private final ReentrantLock lockCarrilVial;

    /**
     * Construye el gestor de rutas de paso y guardado.
     *
     * @param andenExclusivo53A Instancia del andén exclusivo asignado al ramal 53-A (capacidad =
     *     1).
     * @param capacidadZonaParqueo Número máximo de unidades (53-A + 53-J + 53-E) que pueden esperar
     *     simultáneamente en la zona física de parqueo.
     * @throws IllegalArgumentException si el andén exclusivo es nulo o si la capacidad no es
     *     positiva.
     */
    public GestorRutasPasoGuardado(Anden andenExclusivo53A, int capacidadZonaParqueo) {
        if (andenExclusivo53A == null) {
            throw new IllegalArgumentException(
                    "El andén exclusivo del ramal 53-A debe ser una instancia válida.");
        }
        if (capacidadZonaParqueo <= 0) {
            throw new IllegalArgumentException(
                    "La capacidad de la zona de parqueo debe ser mayor a cero.");
        }

        this.semaforoZonaParqueo = new Semaphore(capacidadZonaParqueo, true);
        this.busesEnZonaParqueo = ConcurrentHashMap.newKeySet();
        this.autobusesPorIdEnZonaParqueo = new ConcurrentHashMap<>();
        this.colaLlamadoAndenExclusivo53A = new ConcurrentLinkedQueue<>();

        this.andenExclusivo53A = andenExclusivo53A;
        this.horaIngresoAbordajePorBus = new ConcurrentHashMap<>();
        this.lockAnden53A = new ReentrantLock();

        this.carrilBloqueado = new EnumMap<>(CarrilVial.class);
        this.tiempoInicioBloqueoCarril = new EnumMap<>(CarrilVial.class);
        for (CarrilVial carril : CarrilVial.values()) {
            carrilBloqueado.put(carril, Boolean.FALSE);
        }
        this.segundosAcumuladosObstruccion = new DoubleAdder();
        this.lockCarrilVial = new ReentrantLock();
    }

    // ============================================================
    //  1. SEMÁFORO VIRTUAL: CAPACIDAD DE LA ZONA DE PARQUEO
    // ============================================================

    /**
     * Registra el ingreso de una unidad a la zona de parqueo compartida (desembarque y espera de
     * turno). Si la zona ya alcanzó su capacidad física máxima, esta llamada se <b>bloquea</b>
     * hasta que otra unidad libere un cupo mediante {@link #liberarZonaParqueo(Autobus)} o {@link
     * #avanzarSiguienteAAndenExclusivo53A(double)}.
     *
     * <p>Este bloqueo es seguro bajo el modelo de hilos virtuales de Java 21: {@link
     * Semaphore#acquire()} desmonta el hilo virtual de su carrier thread mientras espera, sin
     * "clavarlo" (thread pinning), a diferencia de un bloque {@code synchronized}.
     *
     * @param autobus Unidad de los ramales 53-A, 53-J o 53-E que ingresa a esperar.
     * @param tiempoActual Instante virtual de simulación en que ocurre el ingreso (reservado para
     *     uso futuro de trazabilidad; no se usa aún en el cálculo interno).
     * @throws IllegalArgumentException si el autobús es nulo o no pertenece a un ramal autorizado a
     *     usar la zona de parqueo compartida (53-A, 53-J, 53-E).
     * @throws IllegalStateException si el hilo es interrumpido mientras esperaba un cupo
     *     disponible.
     */
    /** Ingreso sin espera para el hilo que serializa la sesión simulada. */
    public boolean intentarIngresoZonaParqueo(Autobus autobus, double tiempoActual) {
        Objects.requireNonNull(autobus);
        validarRamalDeZonaParqueo(autobus);
        lockAnden53A.lock();
        try {
            if (busesEnZonaParqueo.contains(autobus.getId()))
                throw new IllegalArgumentException("La unidad ya está en parqueo");
            if (!semaforoZonaParqueo.tryAcquire()) return false;
            busesEnZonaParqueo.add(autobus.getId());
            autobusesPorIdEnZonaParqueo.put(autobus.getId(), autobus);
            if (autobus.getRamal() == Ramal.RUTA_53A) colaLlamadoAndenExclusivo53A.offer(autobus);
            return true;
        } finally {
            lockAnden53A.unlock();
        }
    }

    public void registrarIngresoZonaParqueo(Autobus autobus, double tiempoActual) {
        Objects.requireNonNull(
                autobus, "No se puede registrar el ingreso a parqueo de un autobús nulo.");
        validarRamalDeZonaParqueo(autobus);

        try {
            semaforoZonaParqueo.acquire();
        } catch (InterruptedException excepcionInterrupcion) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(
                    "El hilo fue interrumpido mientras esperaba un cupo en la zona de parqueo para"
                        + " la unidad "
                            + autobus.getId()
                            + ".",
                    excepcionInterrupcion);
        }

        if (autobus.getRamal() == Ramal.RUTA_53A) {
            lockAnden53A.lock();
            try {
                busesEnZonaParqueo.add(autobus.getId());
                autobusesPorIdEnZonaParqueo.put(autobus.getId(), autobus);
                colaLlamadoAndenExclusivo53A.offer(autobus);
            } finally {
                lockAnden53A.unlock();
            }
        } else {
            busesEnZonaParqueo.add(autobus.getId());
            autobusesPorIdEnZonaParqueo.put(autobus.getId(), autobus);
        }
        // Nota: la 53-J desembarca en esta misma zona (UBICACION_DESEMBARQUE_53J) pero su
        // llamado a andén no se gestiona con una cola local aquí (ver liberarZonaParqueo);
        // la 53-E, si es autorizada a descanso por GestorAndenTandem, reutiliza este mismo
        // semáforo para reflejar la restricción física compartida de la zona.
    }

    /**
     * Libera de forma genérica el cupo de parqueo ocupado por una unidad que avanza hacia su andén
     * de abordaje, sin realizar ninguna asignación de andén (esa responsabilidad es del gestor
     * correspondiente a esa unidad: este mismo gestor para 53-A vía {@link
     * #avanzarSiguienteAAndenExclusivo53A(double)}, o el llamador externo para 53-J y 53-E).
     *
     * @param autobus Unidad que abandona la zona de parqueo.
     * @throws IllegalArgumentException si el autobús es nulo o no se encontraba registrado
     *     actualmente en la zona de parqueo.
     */
    public void liberarZonaParqueo(Autobus autobus) {
        Objects.requireNonNull(
                autobus, "No se puede liberar el cupo de parqueo de un autobús nulo.");
        boolean requiereLock53A = autobus.getRamal() == Ramal.RUTA_53A;
        if (requiereLock53A) lockAnden53A.lock();
        try {
            if (!busesEnZonaParqueo.remove(autobus.getId())) {
                throw new IllegalArgumentException(
                        "La unidad "
                                + autobus.getId()
                                + " no se encuentra registrada en la zona de parqueo.");
            }
            autobusesPorIdEnZonaParqueo.remove(autobus.getId());
            if (requiereLock53A) colaLlamadoAndenExclusivo53A.remove(autobus);
            semaforoZonaParqueo.release();
        } finally {
            if (requiereLock53A) lockAnden53A.unlock();
        }
    }

    /**
     * @return el número de cupos de parqueo actualmente disponibles (sin ocupar).
     */
    public int getCuposDisponiblesZonaParqueo() {
        return semaforoZonaParqueo.availablePermits();
    }

    /**
     * @return {@code true} si la zona de parqueo alcanzó su capacidad máxima y no admite el ingreso
     *     de más unidades sin esperar.
     */
    public boolean zonaParqueoLlena() {
        return semaforoZonaParqueo.availablePermits() == 0;
    }

    /**
     * Valida que una unidad pertenezca a uno de los tres ramales autorizados a compartir la zona
     * física de parqueo.
     *
     * @param autobus Unidad a validar.
     * @throws IllegalArgumentException si el ramal no es 53-A, 53-J ni 53-E.
     */
    private void validarRamalDeZonaParqueo(Autobus autobus) {
        Ramal ramal = autobus.getRamal();
        if (ramal != Ramal.RUTA_53A && ramal != Ramal.RUTA_53J && ramal != Ramal.RUTA_53E) {
            throw new IllegalArgumentException(
                    "La zona de parqueo compartida solo admite unidades de los ramales 53-A, 53-J o"
                        + " 53-E. Ramal recibido: "
                            + ramal);
        }
    }

    // ============================================================
    //  2. RUTA 53-A: LLAMADO A ANDÉN Y ABORDAJE NETO
    // ============================================================

    /**
     * Llama a la unidad 53-A más antigua en espera dentro de la zona de parqueo (orden FIFO) para
     * que avance a su andén exclusivo únicamente a abordar pasajeros. Al llamarla, se libera de
     * inmediato su cupo en la zona de parqueo (permitiendo el ingreso de otra unidad en espera) y
     * se marca el inicio de la ventana de abordaje neto.
     *
     * @param tiempoActual Instante virtual de simulación en que ocurre el llamado.
     * @return la unidad llamada a andén, o {@link Optional#empty()} si no había ninguna unidad 53-A
     *     esperando en la zona de parqueo.
     * @throws IllegalStateException si el andén exclusivo ya se encuentra ocupado (no debería
     *     ocurrir si el llamador respeta la disponibilidad del andén antes de invocar este método).
     */
    public Optional<Autobus> avanzarSiguienteAAndenExclusivo53A(double tiempoActual) {
        lockAnden53A.lock();
        try {
            if (andenExclusivo53A.estaLleno()) {
                return Optional.empty();
            }

            Autobus siguienteBus = colaLlamadoAndenExclusivo53A.peek();
            if (siguienteBus == null) {
                return Optional.empty();
            }

            Autobus retirado = colaLlamadoAndenExclusivo53A.poll();
            if (retirado == null || !retirado.equals(siguienteBus)) {
                return Optional.empty();
            }
            busesEnZonaParqueo.remove(retirado.getId());
            autobusesPorIdEnZonaParqueo.remove(retirado.getId());
            semaforoZonaParqueo.release();

            andenExclusivo53A.asignarAutobus(siguienteBus);
            horaIngresoAbordajePorBus.put(siguienteBus.getId(), tiempoActual);

            return Optional.of(siguienteBus);
        } finally {
            lockAnden53A.unlock();
        }
    }

    /**
     * Libera el andén exclusivo del ramal 53-A tras el despacho de la unidad y evalúa la duración
     * de su abordaje neto (desde que fue llamada a andén hasta su despacho), contrastándola contra
     * los umbrales operativos {@link #TIEMPO_ABORDAJE_MINIMO_MINUTOS} y {@link
     * #TIEMPO_ABORDAJE_MAXIMO_MINUTOS}.
     *
     * @param autobus Unidad que libera el andén al ser despachada.
     * @param tiempoActual Instante virtual de simulación en que ocurre el despacho.
     * @return el diagnóstico operativo del abordaje observado, listo para registrarse en la
     *     bitácora de telemetría de la simulación.
     * @throws IllegalArgumentException si el autobús es nulo, no se encuentra estacionado en el
     *     andén, o no tiene un registro previo de ingreso a abordaje.
     */
    public EvaluacionPermanenciaAnden liberarAndenTrasAbordaje(
            Autobus autobus, double tiempoActual) {
        Objects.requireNonNull(
                autobus, "No se puede liberar el andén exclusivo de un autobús nulo.");

        lockAnden53A.lock();
        try {
            andenExclusivo53A.liberarAutobus(autobus);

            Double horaIngreso = horaIngresoAbordajePorBus.remove(autobus.getId());
            if (horaIngreso == null) {
                throw new IllegalArgumentException(
                        "La unidad "
                                + autobus.getId()
                                + " no tiene un registro previo de ingreso a abordaje.");
            }

            double duracionAbordaje = tiempoActual - horaIngreso;
            if (duracionAbordaje < TIEMPO_ABORDAJE_MINIMO_MINUTOS) {
                return EvaluacionPermanenciaAnden.ANOMALIA_ABORDAJE_INSUFICIENTE;
            }
            if (duracionAbordaje > TIEMPO_ABORDAJE_MAXIMO_MINUTOS) {
                return EvaluacionPermanenciaAnden.ANOMALIA_OBSTRUCCION_POR_CARGA;
            }
            return EvaluacionPermanenciaAnden.DENTRO_DE_RANGO;
        } finally {
            lockAnden53A.unlock();
        }
    }

    // ============================================================
    //  3. RUTAS 53-J Y 53-D: PENALIZACIÓN ESTOCÁSTICA POR REVERSA
    // ============================================================

    /**
     * Calcula la penalización de tiempo estocástica que sufre una unidad al ejecutar su maniobra
     * obligatoria de salida en reversa al abandonar la terminal hacia la vía pública, emulando el
     * retraso físico real causado por la falta de visibilidad del operador cuando el pasillo común
     * presenta alta densidad de unidades.
     *
     * <p>Esta restricción física es compartida por los ramales <b>53-J</b> y <b>53-D</b>, cuyas
     * unidades ejecutan la misma maniobra de retroceso crítico al salir de sus posiciones, por lo
     * que ambos ramales son válidos para este cálculo.
     *
     * <p>La penalización se compone de tres términos:
     *
     * <ol>
     *   <li>Una penalización base fija ({@value #PENALIZACION_BASE_REVERSA_SEGUNDOS} s), inherente
     *       a la maniobra en sí misma.
     *   <li>Un término proporcional a la densidad de buses en el pasillo ({@value
     *       #FACTOR_PENALIZACION_POR_DENSIDAD_SEGUNDOS} s por unidad de densidad), que modela la
     *       necesidad de maniobras de precaución adicionales.
     *   <li>Un componente aleatorio uniforme en {@code [0, }{@value
     *       #RANGO_ALEATORIO_MAXIMO_SEGUNDOS}{@code )} segundos, que introduce la variabilidad
     *       estocástica propia de factores humanos no determinísticos (reacción del operador,
     *       peatones cruzando, etc.).
     * </ol>
     *
     * Es una función pura: no muta estado interno del gestor ni requiere bloqueo alguno, por lo que
     * puede invocarse concurrentemente desde cualquier hilo virtual sin contención. Se usa {@link
     * ThreadLocalRandom#current()} en vez de una instancia compartida de {@code Random}
     * precisamente para evitar dicha contención entre hilos concurrentes.
     *
     * @param autobus Unidad del ramal 53-J o 53-D que ejecuta la maniobra de salida.
     * @param densidadBusesEnPasillo Número de unidades presentes en el pasillo común en el instante
     *     de la maniobra (debe ser mayor o igual a cero).
     * @return la penalización total de tiempo, en segundos, a sumar al tiempo de despacho de la
     *     unidad.
     * @throws IllegalArgumentException si el autobús es nulo, no pertenece a los ramales 53-J o
     *     53-D, o la densidad indicada es negativa.
     */
    public double calcularPenalizacionSalidaReversa(Autobus autobus, int densidadBusesEnPasillo) {
        Objects.requireNonNull(
                autobus, "No se puede calcular la penalización de reversa para un autobús nulo.");
        Ramal ramal = autobus.getRamal();
        if (ramal != Ramal.RUTA_53J && ramal != Ramal.RUTA_53D) {
            throw new IllegalArgumentException(
                    "La penalización de salida en reversa solo aplica a los ramales 53-J o 53-D."
                        + " Ramal recibido: "
                            + ramal);
        }
        if (densidadBusesEnPasillo < 0) {
            throw new IllegalArgumentException(
                    "La densidad de buses en el pasillo no puede ser negativa: "
                            + densidadBusesEnPasillo);
        }

        double penalizacionPorDensidad =
                densidadBusesEnPasillo * FACTOR_PENALIZACION_POR_DENSIDAD_SEGUNDOS;
        double componenteAleatorio =
                ThreadLocalRandom.current().nextDouble(0.0, RANGO_ALEATORIO_MAXIMO_SEGUNDOS);

        return PENALIZACION_BASE_REVERSA_SEGUNDOS + penalizacionPorDensidad + componenteAleatorio;
    }

    // ============================================================
    //  4. RUTAS 53-C / 53-K: INTERFAZ VIAL PÚBLICA BIDIRECCIONAL
    // ============================================================

    /**
     * Traduce el identificador de un lector RFID de exterior a su carril vial asociado, según el
     * mapeo físico de la Calle a Nahulingo.
     *
     * @param idLector Identificador del lector físico ({@value #ID_LECTOR_SENTIDO_IDA} o {@value
     *     #ID_LECTOR_SENTIDO_REGRESO}).
     * @return el {@link CarrilVial} correspondiente.
     * @throws IllegalArgumentException si el identificador no corresponde a ninguno de los dos
     *     lectores de exterior.
     */
    public CarrilVial mapearLectorACarril(int idLector) {
        if (idLector == ID_LECTOR_SENTIDO_IDA) {
            return CarrilVial.IDA;
        }
        if (idLector == ID_LECTOR_SENTIDO_REGRESO) {
            return CarrilVial.REGRESO;
        }
        throw new IllegalArgumentException(
                "El lector "
                        + idLector
                        + " no corresponde a ninguno de los lectores de exterior (7 = Ida, 8 ="
                        + " Regreso).");
    }

    /**
     * Registra la detención de una unidad de los ramales 53-C o 53-K sobre el carril indicado,
     * activando el estado lógico de bloqueo. Debe invocarse al recibirse la trama del lector RFID
     * de exterior correspondiente (Lector 7 o Lector 8).
     *
     * @param carril Carril vial afectado por la detención (Ida o Regreso).
     * @param autobus Unidad que se detiene sobre la vía pública.
     * @param tiempoActual Instante virtual de simulación en que inicia la detención.
     * @throws IllegalArgumentException si el autobús es nulo, no pertenece a un ramal de interfaz
     *     vial bidireccional, o el carril ya se encuentra bloqueado.
     */
    public void registrarDetencionEnCarril(
            CarrilVial carril, Autobus autobus, double tiempoActual) {
        Objects.requireNonNull(carril, "El carril vial no puede ser nulo.");
        Objects.requireNonNull(autobus, "No se puede registrar la detención de un autobús nulo.");
        if (!autobus.getRamal().esInterfazVialBidireccional()) {
            throw new IllegalArgumentException(
                    "Solo las unidades de los ramales 53-C o 53-K pueden detenerse en la Calle a"
                        + " Nahulingo. Ramal recibido: "
                            + autobus.getRamal());
        }

        lockCarrilVial.lock();
        try {
            if (Boolean.TRUE.equals(carrilBloqueado.get(carril))) {
                throw new IllegalArgumentException(
                        "El carril " + carril + " ya se encuentra bloqueado por otra unidad.");
            }
            carrilBloqueado.put(carril, Boolean.TRUE);
            tiempoInicioBloqueoCarril.put(carril, tiempoActual);
        } finally {
            lockCarrilVial.unlock();
        }
    }

    /**
     * Libera el bloqueo lógico del carril indicado y acumula, de forma segura entre hilos, los
     * segundos de obstrucción generados por la detención recién finalizada.
     *
     * @param carril Carril vial a liberar (Ida o Regreso).
     * @param tiempoActual Instante virtual de simulación en que finaliza la detención.
     * @return la duración, en la misma unidad temporal del reloj de simulación, de la obstrucción
     *     recién finalizada.
     * @throws IllegalArgumentException si el carril es nulo o no se encontraba bloqueado.
     */
    public double liberarCarril(CarrilVial carril, double tiempoActual) {
        Objects.requireNonNull(carril, "El carril vial no puede ser nulo.");

        lockCarrilVial.lock();
        try {
            Double tiempoInicio = tiempoInicioBloqueoCarril.remove(carril);
            if (tiempoInicio == null || !Boolean.TRUE.equals(carrilBloqueado.get(carril))) {
                throw new IllegalArgumentException(
                        "El carril " + carril + " no se encontraba bloqueado.");
            }

            carrilBloqueado.put(carril, Boolean.FALSE);
            double duracionObstruccion = (tiempoActual - tiempoInicio) * 60.0;
            segundosAcumuladosObstruccion.add(duracionObstruccion);
            return duracionObstruccion;
        } finally {
            lockCarrilVial.unlock();
        }
    }

    /**
     * @param carril Carril vial a consultar.
     * @return {@code true} si el carril indicado se encuentra actualmente bloqueado.
     */
    public boolean estaCarrilBloqueado(CarrilVial carril) {
        lockCarrilVial.lock();
        try {
            return Boolean.TRUE.equals(carrilBloqueado.get(carril));
        } finally {
            lockCarrilVial.unlock();
        }
    }

    /**
     * @return el total acumulado de segundos de obstrucción vial registrados en ambos carriles
     *     desde el inicio de la simulación, para uso del módulo de {@code EstimadorRetrasoVial}.
     */
    public double getSegundosAcumuladosObstruccion() {
        return segundosAcumuladosObstruccion.sum();
    }

    // ============================================================
    //  UTILIDADES INTERNAS
    // ============================================================

    /**
     * @return el andén exclusivo gestionado para el ramal 53-A.
     */
    public Anden getAndenExclusivo53A() {
        return andenExclusivo53A;
    }

    public boolean estaBusEnZonaParqueo(String idAutobus) {
        if (idAutobus == null) return false;
        // Consulta atómica sobre el Set concurrente de la infraestructura
        return this.busesEnZonaParqueo.contains(idAutobus);
    }

    public List<Autobus> obtenerAutobusesEnZonaParqueo() {
        return List.copyOf(autobusesPorIdEnZonaParqueo.values());
    }

    public boolean estaBusEnAndenExclusivo53A(Autobus autobus) {
        if (autobus == null) return false;
        lockAnden53A.lock();
        try {
            return andenExclusivo53A.getAutobusesEstacionados().contains(autobus);
        } finally {
            lockAnden53A.unlock();
        }
    }

    public List<Autobus> obtenerAutobuses53AEnEspera() {
        lockAnden53A.lock();
        try {
            return List.copyOf(colaLlamadoAndenExclusivo53A);
        } finally {
            lockAnden53A.unlock();
        }
    }

    public boolean despacharForzado53A(Autobus autobus, double tiempoActual) {
        if (autobus == null || autobus.getRamal() != Ramal.RUTA_53A) return false;
        lockAnden53A.lock();
        try {
            if (andenExclusivo53A.getAutobusesEstacionados().contains(autobus)) {
                andenExclusivo53A.liberarAutobus(autobus);
                horaIngresoAbordajePorBus.remove(autobus.getId());
                return true;
            }
            if (!busesEnZonaParqueo.remove(autobus.getId())) return false;
            autobusesPorIdEnZonaParqueo.remove(autobus.getId());
            colaLlamadoAndenExclusivo53A.remove(autobus);
            semaforoZonaParqueo.release();
            return true;
        } finally {
            lockAnden53A.unlock();
        }
    }
}
