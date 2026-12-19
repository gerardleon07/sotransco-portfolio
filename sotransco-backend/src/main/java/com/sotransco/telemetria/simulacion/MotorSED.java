package com.sotransco.telemetria.simulacion;

import com.sotransco.telemetria.concurrencia.GestorAndenD;
import com.sotransco.telemetria.concurrencia.GestorAndenTandem;
import com.sotransco.telemetria.concurrencia.GestorRutasPasoGuardado;
import com.sotransco.telemetria.modelo.Anden;
import com.sotransco.telemetria.modelo.Autobus;
import com.sotransco.telemetria.modelo.EstadoOperativo;
import com.sotransco.telemetria.modelo.Ramal;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;

public class MotorSED implements AutoCloseable {
    public record OcupacionAndenSnapshot(String idAnden, int ocupacion, int capacidad) {}

    public record SnapshotEstado(
            double tiempoActual, List<OcupacionAndenSnapshot> ocupacionAndenes) {
        public SnapshotEstado {
            ocupacionAndenes = List.copyOf(ocupacionAndenes);
        }
    }

    private volatile double tiempoActual;
    private final PriorityBlockingQueue<Evento> colaEventosFuturos;
    private final List<String> bitacoraTelemetria;
    private final ExecutorService executorEventosAsincronos;
    private final GestorAndenD gestorAndenD;
    private final GestorAndenTandem gestorAndenTandem;
    private final GestorRutasPasoGuardado gestorRutasPasoGuardado;
    private final ReentrantLock lockTransiciones = new ReentrantLock();
    private volatile boolean cerrado;
    private OperacionSesion operacionSesion;
    private final Map<Long, Double> salidasPorEvento = new HashMap<>();

    public static MotorSED paraSesion() {
        return paraSesion(5.0, 15.0);
    }

    public static MotorSED paraSesion(double umbral, double salidaTrasLlegada) {
        return paraSesion(
                com.sotransco.telemetria.backend.ConfiguracionOperacion.predeterminada(
                        umbral, salidaTrasLlegada));
    }

    public static MotorSED paraSesion(
            com.sotransco.telemetria.backend.ConfiguracionOperacion config) {
        MotorSED motor =
                new MotorSED(
                        new GestorAndenD(new Anden("53D-I", 1), new Anden("53D-D", 1)),
                        new GestorAndenTandem(new Anden("2A", 1), new Anden("2B", 1)),
                        new GestorRutasPasoGuardado(new Anden("53A", 1), 5));
        motor.operacionSesion = new OperacionSesion(config);
        return motor;
    }

    public void procesarRegistroSesion(Autobus bus, String lector, boolean llegada) {
        procesarRegistroSesion(
                bus, lector, llegada ? TipoEvento.LLEGADA_BUS : TipoEvento.DESPACHO, null);
    }

    public void procesarRegistroSesion(Autobus bus, String lector, TipoEvento tipo) {
        procesarRegistroSesion(bus, lector, tipo, null);
    }

    public void procesarRegistroSesion(Autobus bus, String lector, TipoEvento tipo, Double salida) {
        lockTransiciones.lock();
        try {
            if (operacionSesion == null || cerrado || estadoActual != EstadoSimulacion.EJECUTANDO)
                throw new IllegalArgumentException("La sesión debe estar ejecutándose");
            Evento evento = new Evento(tipo, tiempoActual, Objects.requireNonNull(bus), lector, 0);
            if (salida != null) salidasPorEvento.put(evento.getIdEvento(), salida);
            programarEvento(evento);
            ejecutarSimulacion(tiempoActual);
        } finally {
            lockTransiciones.unlock();
        }
    }

    public Map<String, String> ubicacionesSesion() {
        lockTransiciones.lock();
        try {
            return operacionSesion.posiciones();
        } finally {
            lockTransiciones.unlock();
        }
    }

    public Map<String, String> estadosUnidadesSesion() {
        lockTransiciones.lock();
        try {
            return operacionSesion.estados();
        } finally {
            lockTransiciones.unlock();
        }
    }

    public Map<String, OperacionSesion.Detalle> detallesSesion() {
        lockTransiciones.lock();
        try {
            return operacionSesion.detalles();
        } finally {
            lockTransiciones.unlock();
        }
    }

    public Map<String, List<String>> colasSesion() {
        lockTransiciones.lock();
        try {
            return operacionSesion.colas();
        } finally {
            lockTransiciones.unlock();
        }
    }

    public String referenciaSesion(String id) {
        lockTransiciones.lock();
        try {
            return operacionSesion.referencia(id);
        } finally {
            lockTransiciones.unlock();
        }
    }

    public List<OperacionSesion.Hito> consumirHitosSesion() {
        lockTransiciones.lock();
        try {
            return operacionSesion.consumirHitos();
        } finally {
            lockTransiciones.unlock();
        }
    }

    public enum EstadoSimulacion {
        DETENIDO,
        EJECUTANDO,
        PAUSADO
    }

    private volatile EstadoSimulacion estadoActual = EstadoSimulacion.DETENIDO;
    private final AtomicInteger relojLogico = new AtomicInteger(0);

    public MotorSED(
            GestorAndenD gestorAndenD,
            GestorAndenTandem gestorAndenTandem,
            GestorRutasPasoGuardado gestorRutasPasoGuardado) {
        if (gestorAndenD == null || gestorAndenTandem == null || gestorRutasPasoGuardado == null) {
            throw new IllegalArgumentException(
                    "Los tres gestores de concurrencia deben ser instancias válidas.");
        }
        this.tiempoActual = 0.0;
        this.colaEventosFuturos = new PriorityBlockingQueue<>();
        this.bitacoraTelemetria = Collections.synchronizedList(new ArrayList<>());
        this.executorEventosAsincronos =
                Executors.newSingleThreadExecutor(Thread.ofVirtual().factory());
        this.gestorAndenD = gestorAndenD;
        this.gestorAndenTandem = gestorAndenTandem;
        this.gestorRutasPasoGuardado = gestorRutasPasoGuardado;
    }

    public void programarEvento(Evento evento) {
        Objects.requireNonNull(
                evento, "No se puede programar un evento nulo en la Cola de Eventos Futuros.");
        lockTransiciones.lock();
        try {
            if (!cerrado) colaEventosFuturos.offer(evento);
        } finally {
            lockTransiciones.unlock();
        }
    }

    public void ejecutarSimulacion(double tiempoMaximo) {
        if (cerrado) return;
        if (!Double.isFinite(tiempoMaximo) || tiempoMaximo < 0) {
            throw new IllegalArgumentException(
                    "El tiempo máximo de simulación no puede ser negativo: " + tiempoMaximo);
        }

        lockTransiciones.lock();
        try {
            if (cerrado) return;
            if (tiempoMaximo < tiempoActual) {
                throw new IllegalArgumentException("El reloj del motor no puede retroceder.");
            }
            while (!colaEventosFuturos.isEmpty()) {
                Evento proximoEvento = colaEventosFuturos.peek();
                if (proximoEvento == null || proximoEvento.getTiempoEjecucion() > tiempoMaximo)
                    break;
                Evento evento = colaEventosFuturos.poll();
                if (evento == null) continue;
                this.tiempoActual = Math.max(this.tiempoActual, evento.getTiempoEjecucion());
                despacharEvento(evento);
            }

            if (operacionSesion != null) operacionSesion.avanzar(tiempoMaximo);
            this.tiempoActual = tiempoMaximo;
        } finally {
            lockTransiciones.unlock();
        }
    }

    private void despacharEvento(Evento evento) {
        if (operacionSesion != null) {
            operacionSesion.procesar(evento, salidasPorEvento.remove(evento.getIdEvento()));
            return;
        }
        switch (evento.getTipo()) {
            case SALIDA_PARQUEO -> procesarSalidaParqueo(evento);
            case LLEGADA_BUS -> procesarLlegadaBus(evento);
            case FIN_DESEMBARQUE -> procesarFinDesembarque(evento);
            case INICIO_ABORDAJE -> procesarInicioAbordaje(evento);
            case FIN_ABORDAJE -> procesarFinAbordaje(evento);
            case DESPACHO -> procesarDespacho(evento);
            case RETRASO_VIAL_EXTERNO -> procesarRetrasoVialExterno(evento);
        }
    }

    private void procesarLlegadaBus(Evento evento) {
        Autobus autobus = evento.getAutobusInvolucrado().orElse(null);
        if (autobus == null) return;
        Ramal ramal = autobus.getRamal();
        EstadoOperativo anterior = autobus.getEstado();

        if (ramal == Ramal.RUTA_53D) {
            boolean asignado = gestorAndenD.solicitarAnden(autobus).isPresent();
            autobus.setEstado(
                    asignado ? EstadoOperativo.DESEMBARCANDO : EstadoOperativo.DESCANSANDO);
            registrarBitacora(
                    asignado ? "ASIGNACION_ANDEN" : "INGRESO_ZONA_PARQUEO",
                    autobus,
                    anterior,
                    null);
        } else if (ramal == Ramal.RUTA_53G || ramal == Ramal.RUTA_53E) {
            boolean asignado = gestorAndenTandem.solicitarPosicionTandem(autobus).isPresent();
            autobus.setEstado(
                    asignado ? EstadoOperativo.DESEMBARCANDO : EstadoOperativo.DESCANSANDO);
            registrarBitacora(
                    asignado ? "ASIGNACION_ANDEN" : "INGRESO_ZONA_PARQUEO",
                    autobus,
                    anterior,
                    null);
        } else if (ramal == Ramal.RUTA_53A || ramal == Ramal.RUTA_53J) {
            autobus.setEstado(EstadoOperativo.DESCANSANDO);
            registrarBitacora("INGRESO_ZONA_PARQUEO", autobus, anterior, null);
            double tiempoLogicoCapturado = tiempoActual;
            executorEventosAsincronos.submit(
                    () -> {
                        gestorRutasPasoGuardado.registrarIngresoZonaParqueo(
                                autobus, tiempoLogicoCapturado);
                        programarEvento(
                                new Evento(
                                        TipoEvento.SALIDA_PARQUEO, tiempoLogicoCapturado, autobus));
                    });
        } else if (ramal.esInterfazVialBidireccional()) {
            gestorRutasPasoGuardado.registrarDetencionEnCarril(
                    resolverCarril(evento), autobus, tiempoActual);
        }
    }

    private void procesarSalidaParqueo(Evento evento) {
        Autobus autobus = evento.getAutobusInvolucrado().orElse(null);
        if (autobus == null) return;
        Ramal ramal = autobus.getRamal();

        if (ramal == Ramal.RUTA_53A) {
            gestorRutasPasoGuardado
                    .avanzarSiguienteAAndenExclusivo53A(tiempoActual)
                    .ifPresent(
                            bus -> {
                                EstadoOperativo anterior = bus.getEstado();
                                bus.setEstado(EstadoOperativo.ABORDANDO);
                                registrarBitacora("ASIGNACION_ANDEN", bus, anterior, null);
                            });
        } else if (ramal == Ramal.RUTA_53J || ramal == Ramal.RUTA_53E) {
            EstadoOperativo anterior = autobus.getEstado();
            gestorRutasPasoGuardado.liberarZonaParqueo(autobus);
            autobus.setEstado(EstadoOperativo.ABORDANDO);
            registrarBitacora("ASIGNACION_ANDEN", autobus, anterior, null);
        }
    }

    private void procesarFinDesembarque(Evento evento) {
        Autobus autobus = evento.getAutobusInvolucrado().orElse(null);
        if (autobus == null) return;

        if (autobus.getRamal() == Ramal.RUTA_53E) {
            EstadoOperativo anterior = autobus.getEstado();
            long minutosDesviacion = Math.round(evento.getPenalizacionSegundos() / 60.0);
            GestorAndenTandem.DecisionDespacho53E decision =
                    gestorAndenTandem.evaluarTiempoDespacho(autobus, minutosDesviacion);
            gestorAndenTandem.liberarPosicionTandem(autobus);

            if (decision == GestorAndenTandem.DecisionDespacho53E.AUTORIZADO_DESCANSO_CONTRAFLUJO) {
                autobus.setEstado(EstadoOperativo.DESCANSANDO);
                registrarBitacora("INGRESO_ZONA_PARQUEO", autobus, anterior, null);
                double tiempoLogicoCapturado = tiempoActual;
                executorEventosAsincronos.submit(
                        () -> {
                            gestorRutasPasoGuardado.registrarIngresoZonaParqueo(
                                    autobus, tiempoLogicoCapturado);
                            programarEvento(
                                    new Evento(
                                            TipoEvento.SALIDA_PARQUEO,
                                            tiempoLogicoCapturado,
                                            autobus));
                        });
            } else {
                autobus.setEstado(EstadoOperativo.ABORDANDO);
                registrarBitacora("ASIGNACION_ANDEN", autobus, anterior, null);
            }
        } else if (autobus.getRamal() == Ramal.RUTA_53G) {
            registrarBitacora("FIN_DESEMBARQUE", autobus, autobus.getEstado(), null);
        }
    }

    private void procesarInicioAbordaje(Evento evento) {
        Autobus autobus = evento.getAutobusInvolucrado().orElse(null);
        if (autobus == null || autobus.getRamal() != Ramal.RUTA_53G) return;
        EstadoOperativo anterior = autobus.getEstado();
        autobus.setEstado(EstadoOperativo.ABORDANDO);
        registrarBitacora("ASIGNACION_ANDEN", autobus, anterior, null);
    }

    private void procesarFinAbordaje(Evento evento) {
        Autobus autobus = evento.getAutobusInvolucrado().orElse(null);
        if (autobus == null || autobus.getRamal() != Ramal.RUTA_53G) return;
        EstadoOperativo anterior = autobus.getEstado();
        gestorAndenTandem.liberarPosicionTandem(autobus);
        registrarBitacora("FINALIZAR_ABORDAJE", autobus, anterior, null);
    }

    private void procesarDespacho(Evento evento) {
        Autobus autobus = evento.getAutobusInvolucrado().orElse(null);
        if (autobus == null || autobus.getEstado() == EstadoOperativo.DESPACHADO) return;
        Ramal ramal = autobus.getRamal();
        EstadoOperativo anterior = autobus.getEstado();

        if (ramal == Ramal.RUTA_53D) {
            gestorAndenD.liberarAnden(autobus);
        } else if (ramal == Ramal.RUTA_53A) {
            GestorRutasPasoGuardado.EvaluacionPermanenciaAnden diagnostico =
                    gestorRutasPasoGuardado.liberarAndenTrasAbordaje(autobus, tiempoActual);
            registrarBitacora("FINALIZAR_ABORDAJE", autobus, anterior, diagnostico.name());
        }

        autobus.setEstado(EstadoOperativo.DESPACHADO);
        registrarBitacora("DESPACHO", autobus, anterior, null);
        if (ramal == Ramal.RUTA_53A) avanzarSiguiente53A();
    }

    private void avanzarSiguiente53A() {
        gestorRutasPasoGuardado
                .avanzarSiguienteAAndenExclusivo53A(tiempoActual)
                .ifPresent(
                        bus -> {
                            EstadoOperativo anterior = bus.getEstado();
                            bus.setEstado(EstadoOperativo.ABORDANDO);
                            registrarBitacora("ASIGNACION_ANDEN", bus, anterior, null);
                        });
    }

    private void procesarRetrasoVialExterno(Evento evento) {
        Optional<Autobus> autobusOpt = evento.getAutobusInvolucrado();
        if (autobusOpt.isEmpty()) {
            bitacoraTelemetria.add(
                    "[RETRASO_VIAL_EXTERNO][t=" + tiempoActual + "][sin unidad asociada]");
            return;
        }
        Autobus autobus = autobusOpt.get();
        GestorRutasPasoGuardado.CarrilVial carril = resolverCarril(evento);
        if (gestorRutasPasoGuardado.estaCarrilBloqueado(carril)) {
            gestorRutasPasoGuardado.liberarCarril(carril, tiempoActual);
        } else {
            bitacoraTelemetria.add(
                    "[RETRASO_VIAL_EXTERNO][t="
                            + tiempoActual
                            + "][carril "
                            + carril
                            + " no bloqueado]");
        }
        bitacoraTelemetria.add(
                "[RETRASO_VIAL_EXTERNO][t="
                        + tiempoActual
                        + "]["
                        + autobus.getId()
                        + "]["
                        + autobus.getRamal()
                        + "]");
    }

    public void programarDespachoConPenalizacionReversa(
            Autobus autobus, double tiempoBaseDespacho) {
        if (autobus == null) return;
        int densidad = ThreadLocalRandom.current().nextInt(0, 5);
        double penalizacionSegundos =
                gestorRutasPasoGuardado.calcularPenalizacionSalidaReversa(autobus, densidad);
        double tiempoFinal = tiempoBaseDespacho + penalizacionSegundos / 60.0;
        programarEvento(
                Evento.conPenalizacion(
                        TipoEvento.DESPACHO, tiempoFinal, autobus, penalizacionSegundos));
    }

    private GestorRutasPasoGuardado.CarrilVial resolverCarril(Evento evento) {
        int idLector = Integer.parseInt(evento.getIdLector().orElseThrow());
        return gestorRutasPasoGuardado.mapearLectorACarril(idLector);
    }

    private void registrarBitacora(
            String hito, Autobus autobus, EstadoOperativo estadoAnterior, String diagnostico) {
        String linea =
                "["
                        + hito
                        + "][t="
                        + tiempoActual
                        + "]["
                        + autobus.getId()
                        + "]["
                        + autobus.getRamal()
                        + "]["
                        + estadoAnterior
                        + "->"
                        + autobus.getEstado()
                        + "]"
                        + (diagnostico != null ? "[" + diagnostico + "]" : "");
        bitacoraTelemetria.add(linea);
    }

    public List<String> getBitacoraTelemetria() {
        if (operacionSesion != null) {
            lockTransiciones.lock();
            try {
                return operacionSesion.bitacora();
            } finally {
                lockTransiciones.unlock();
            }
        }
        synchronized (bitacoraTelemetria) {
            return List.copyOf(bitacoraTelemetria);
        }
    }

    /**
     * Fuerza la liberación de un autobús de su zona de espera concurrente y programa de forma
     * atómica su abordaje/despacho inmediato en la simulación.
     */
    public boolean forzarReasignacionAnden(Autobus autobus, String andenDestino) {
        if (autobus == null || andenDestino == null) return false;
        lockTransiciones.lock();
        try {
            if (autobus.getEstado() == EstadoOperativo.DESPACHADO) return false;
            EstadoOperativo anterior = autobus.getEstado();
            boolean despachado =
                    switch (autobus.getRamal()) {
                        case RUTA_53D -> gestorAndenD.despacharForzado(autobus);
                        case RUTA_53G -> gestorAndenTandem.despacharForzado(autobus);
                        case RUTA_53E -> {
                            if (gestorAndenTandem.obtenerAutobusesGestionados().contains(autobus)) {
                                yield gestorAndenTandem.despacharForzado(autobus);
                            }
                            if (!gestorRutasPasoGuardado.estaBusEnZonaParqueo(autobus.getId()))
                                yield false;
                            gestorRutasPasoGuardado.liberarZonaParqueo(autobus);
                            yield true;
                        }
                        case RUTA_53A ->
                                gestorRutasPasoGuardado.despacharForzado53A(autobus, tiempoActual);
                        case RUTA_53J -> {
                            if (!gestorRutasPasoGuardado.estaBusEnZonaParqueo(autobus.getId()))
                                yield false;
                            gestorRutasPasoGuardado.liberarZonaParqueo(autobus);
                            yield true;
                        }
                        default -> false;
                    };
            if (!despachado) return false;
            autobus.setEstado(EstadoOperativo.DESPACHADO);
            bitacoraTelemetria.add(
                    String.format(
                            "INTERVENCION_MANUAL: Unidad %s despachada desde %s (Ramal: %s, Estado"
                                + " anterior: %s)",
                            autobus.getId(),
                            andenDestino,
                            autobus.getRamal().name(),
                            anterior.name()));
            if (autobus.getRamal() == Ramal.RUTA_53A) avanzarSiguiente53A();
            return true;
        } finally {
            lockTransiciones.unlock();
        }
    }

    public void procesarFlujoSegundos(int segundosTranscurridos) {
        // Si tu simulación se basa en un bucle interno o cola de eventos,
        // este método sirve como el "tick" del reloj lógico para actualizar estados internos.
        // De momento, lo dejamos con una impresión concisa o una actualización lógica:
        System.out.println(
                "[MotorSED] Reloj sincronizado: +" + segundosTranscurridos + "s en simulación.");
    }

    public void avanzarRelojAtomicamente(double incrementoMinutos) {
        lockTransiciones.lock(); // Blindaje de estado concurrente para Hilos Virtuales
        try {
            if (cerrado || estadoActual != EstadoSimulacion.EJECUTANDO) return;
            if (!Double.isFinite(incrementoMinutos) || incrementoMinutos <= 0)
                throw new IllegalArgumentException("Incremento inválido");
            double tiempoObjetivo = this.tiempoActual + incrementoMinutos;
            ejecutarSimulacion(tiempoObjetivo);
        } finally {
            lockTransiciones.unlock();
        }
    }

    public void avanzarRelojSincronizado() {
        if (estadoActual != EstadoSimulacion.EJECUTANDO) return;
        int minutoSiguiente = relojLogico.incrementAndGet();
        this.avanzarRelojAtomicamente(1.0);
        System.out.println("[MotorSED] Reloj lógico avanzando: " + minutoSiguiente + " min");
    }

    public synchronized void cambiarEstado(EstadoSimulacion nuevoEstado) {
        this.estadoActual = nuevoEstado;
        if (nuevoEstado == EstadoSimulacion.DETENIDO) {
            relojLogico.set(0);
            lockTransiciones.lock();
            try {
                this.tiempoActual = 0.0;
                colaEventosFuturos.clear();
            } finally {
                lockTransiciones.unlock();
            }
        }
        System.out.println("[MotorSED] Control mutado exitosamente a: " + nuevoEstado);
    }

    public EstadoSimulacion getEstadoActual() {
        return estadoActual;
    }

    public double getTiempoActual() {
        return tiempoActual;
    }

    /** Captura el reloj y la ocupación de los andenes bajo el lock de transiciones. */
    public SnapshotEstado obtenerSnapshotEstado() {
        lockTransiciones.lock();
        try {
            if (operacionSesion != null) {
                var posiciones = operacionSesion.posiciones();
                var filas =
                        operacionSesion.capacidades().entrySet().stream()
                                .map(
                                        e ->
                                                new OcupacionAndenSnapshot(
                                                        e.getKey(),
                                                        (int)
                                                                posiciones.values().stream()
                                                                        .filter(e.getKey()::equals)
                                                                        .count(),
                                                        e.getValue()))
                                .toList();
                return new SnapshotEstado(tiempoActual, filas);
            }
            List<OcupacionAndenSnapshot> ocupacion =
                    List.of(
                            snapshot(gestorAndenD.getAndenIzquierdo()),
                            snapshot(gestorAndenD.getAndenDerecho()),
                            snapshot(gestorAndenTandem.getPosicionDelantera2A()),
                            snapshot(gestorAndenTandem.getPosicionTrasera2B()),
                            snapshot(gestorRutasPasoGuardado.getAndenExclusivo53A()));
            return new SnapshotEstado(tiempoActual, ocupacion);
        } finally {
            lockTransiciones.unlock();
        }
    }

    private static OcupacionAndenSnapshot snapshot(Anden anden) {
        return new OcupacionAndenSnapshot(
                anden.getCodigo(), anden.getOcupacionActual(), anden.getCapacidadMaxima());
    }

    public int getCantidadEventosPendientes() {
        return colaEventosFuturos.size();
    }

    public boolean colaEventosVacia() {
        return colaEventosFuturos.isEmpty();
    }

    public GestorAndenD getGestorAndenD() {
        return gestorAndenD;
    }

    public GestorAndenTandem getGestorAndenTandem() {
        return gestorAndenTandem;
    }

    public GestorRutasPasoGuardado getGestorRutasPasoGuardado() {
        return gestorRutasPasoGuardado;
    }

    @Override
    public void close() {
        lockTransiciones.lock();
        try {
            cerrado = true;
            salidasPorEvento.clear();
            executorEventosAsincronos.shutdownNow();
            colaEventosFuturos.clear();
        } finally {
            lockTransiciones.unlock();
        }
    }
}
