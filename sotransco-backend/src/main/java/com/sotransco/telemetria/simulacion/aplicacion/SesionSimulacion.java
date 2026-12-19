package com.sotransco.telemetria.simulacion.aplicacion;

import com.sotransco.telemetria.administracion.sqlite.SettingsDAO;
import com.sotransco.telemetria.config.DashboardProperties;
import com.sotransco.telemetria.infraestructura.sqlite.CatalogoAndenes;
import com.sotransco.telemetria.monitoreo.sqlite.PanelTelemetriaDAO;
import com.sotransco.telemetria.monitoreo.sqlite.TelemetriaDAO;
import com.sotransco.telemetria.operacion.dominio.Autobus;
import com.sotransco.telemetria.operacion.dominio.ConfiguracionOperacion;
import com.sotransco.telemetria.operacion.dominio.Ramal;
import com.sotransco.telemetria.simulacion.dominio.MotorSED;
import com.sotransco.telemetria.simulacion.dominio.TipoEvento;
import com.sotransco.telemetria.web.FalloApi;

import jakarta.annotation.PreDestroy;

import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.*;

@Service
public class SesionSimulacion {
    private final PanelTelemetriaDAO panel;
    private final TelemetriaDAO catalogo;
    private final DashboardProperties propiedades;
    private final SettingsDAO settings;
    private ConfiguracionOperacion configuracion;
    private double umbralCorto;
    private double salidaTrasLlegada;
    private final ExecutorService tareas =
            new ThreadPoolExecutor(
                    1,
                    1,
                    0L,
                    TimeUnit.MILLISECONDS,
                    new ArrayBlockingQueue<>(128),
                    Thread.ofVirtual().name("sesion-simulada-", 0).factory(),
                    new ThreadPoolExecutor.AbortPolicy());
    private MotorSED motor;
    private String sesion = UUID.randomUUID().toString();
    private boolean requiereReinicio;
    private final List<Movimiento> confirmados = new ArrayList<>();

    private record Movimiento(
            String id,
            String placa,
            Ramal ramal,
            int capacidad,
            String lector,
            TipoEvento tipo,
            Double salida,
            double minuto) {
        Autobus crearUnidad() {
            return new Autobus(id, placa, ramal, capacidad);
        }
    }

    /** salidaProgramada es un minuto absoluto del reloj simulado; puede omitirse. */
    public record Peticion(
            String idAutobus,
            String idAnden,
            String eventoLogico,
            String sesionId,
            Double salidaProgramada) {
        public Peticion(String idAutobus, String idAnden, String eventoLogico, String sesionId) {
            this(idAutobus, idAnden, eventoLogico, sesionId, null);
        }
    }

    public SesionSimulacion(
            PanelTelemetriaDAO panel,
            TelemetriaDAO catalogo,
            DashboardProperties propiedades,
            SettingsDAO settings) {
        this.panel = panel;
        this.catalogo = catalogo;
        this.propiedades = propiedades;
        this.settings = settings;
        configurarNuevaSesion();
        this.motor = nuevoMotor();
    }

    private void configurarNuevaSesion() {
        this.configuracion = settings.configuracion();
        this.umbralCorto = configuracion.umbral();
        this.salidaTrasLlegada = configuracion.desfase();
    }

    private MotorSED nuevoMotor() {
        return MotorSED.paraSesion(configuracion);
    }

    /** Serializa la edición de Settings con el reloj, los comandos y la creación de sesiones. */
    public <T> CompletableFuture<T> editarSettings(Callable<T> cambio) {
        return ejecutar(
                () -> {
                    if (motor.getEstadoActual() != MotorSED.EstadoSimulacion.DETENIDO)
                        throw FalloApi.conflicto(
                                "Crea Nueva sesión y mantenla detenida antes de editar Settings");
                    T respuesta = cambio.call();
                    configurarNuevaSesion();
                    motor.close();
                    motor = nuevoMotor();
                    return respuesta;
                });
    }

    private <T> CompletableFuture<T> ejecutar(Callable<T> accion) {
        try {
            return CompletableFuture.supplyAsync(
                    () -> {
                        try {
                            return accion.call();
                        } catch (RuntimeException ex) {
                            throw ex;
                        } catch (Exception ex) {
                            throw new CompletionException(ex);
                        }
                    },
                    tareas);
        } catch (RejectedExecutionException ex) {
            return CompletableFuture.failedFuture(
                    new FalloApi(
                            503,
                            "COLA_OCUPADA",
                            "La sesión está ocupada; consulta el estado antes de reintentar"));
        }
    }

    private void comprobarSalud() {
        if (requiereReinicio)
            throw new IllegalStateException("Crea una nueva sesión: no pudo restaurarse el motor");
    }

    private Map<String, List<String>> accionesDisponibles() {
        Map<String, List<String>> acciones = new LinkedHashMap<>();
        boolean ejecutando =
                !requiereReinicio
                        && motor.getEstadoActual() == MotorSED.EstadoSimulacion.EJECUTANDO;
        motor.estadosUnidadesSesion().entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(
                        e -> {
                            List<String> eventos =
                                    !ejecutando
                                            ? List.of()
                                            : switch (e.getValue()) {
                                                case "DESEMBARCANDO" -> List.of("FIN_DESEMBARQUE");
                                                case "ABORDANDO" -> List.of("FIN_ABORDAJE");
                                                case "ABORDANDO_Y_DESEMBARCANDO" ->
                                                        List.of("FIN_INTERCAMBIO_PASAJEROS");
                                                case "LISTO_PARA_DESPACHO" -> List.of("DESPACHO");
                                                case "DESPACHADO" -> List.of("LLEGADA_BUS");
                                                default -> List.of();
                                            };
                            acciones.put(e.getKey(), eventos);
                        });
        return acciones;
    }

    private List<String> enEspera() {
        return motor.estadosUnidadesSesion().entrySet().stream()
                .filter(e -> e.getValue().equals("EN_ESPERA_ANDEN"))
                .map(Map.Entry::getKey)
                .sorted()
                .toList();
    }

    private Map<String, Object> estadoActual() {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("estadoMotor", motor.getEstadoActual().name());
        r.put("tiempoActual", motor.getTiempoActual());
        r.put("sesionId", sesion);
        r.put("requiereReinicio", requiereReinicio);
        r.put("ubicaciones", motor.ubicacionesSesion());
        r.put("estadosUnidades", motor.estadosUnidadesSesion());
        r.put("detallesUnidades", motor.detallesSesion());
        r.put("colas", motor.colasSesion());
        r.put("enEspera", enEspera());
        r.put("accionesDisponibles", accionesDisponibles());
        r.put(
                "parametros",
                Map.of(
                        "umbralDescansoCortoMinutos",
                        umbralCorto,
                        "salidaTrasLlegadaMinutos",
                        salidaTrasLlegada));
        r.put("bitacoraMotor", motor.getBitacoraTelemetria());
        return r;
    }

    public CompletableFuture<Map<String, Object>> estado() {
        return ejecutar(this::estadoActual);
    }

    public CompletableFuture<Map<String, Object>> comando(String accion) {
        return ejecutar(
                () -> {
                    String orden = accion == null ? "" : accion.trim().toLowerCase(Locale.ROOT);
                    if (!orden.equals("reiniciar")) comprobarSalud();
                    switch (orden) {
                        case "iniciar" -> motor.cambiarEstado(MotorSED.EstadoSimulacion.EJECUTANDO);
                        case "pausar" -> motor.cambiarEstado(MotorSED.EstadoSimulacion.PAUSADO);
                        case "reiniciar" -> {
                            motor.close();
                            configurarNuevaSesion();
                            motor = nuevoMotor();
                            confirmados.clear();
                            requiereReinicio = false;
                            sesion = UUID.randomUUID().toString();
                        }
                        default -> throw new IllegalArgumentException("Comando desconocido");
                    }
                    return estadoActual();
                });
    }

    public CompletableFuture<Void> tick(double minutos) {
        return ejecutar(
                () -> {
                    comprobarSalud();
                    if (!Double.isFinite(minutos) || minutos <= 0)
                        throw new IllegalArgumentException("Tick inválido");
                    if (motor.getEstadoActual() != MotorSED.EstadoSimulacion.EJECUTANDO)
                        return null;
                    double antes = motor.getTiempoActual();
                    try {
                        motor.avanzarRelojAtomicamente(minutos);
                        persistirHitos();
                    } catch (RuntimeException ex) {
                        restaurarMotor(antes, ex);
                        throw ex;
                    }
                    return null;
                });
    }

    private void persistirHitos() {
        var hitos = motor.consumirHitosSesion();
        if (hitos.isEmpty()) return;
        var lote =
                hitos.stream()
                        .map(
                                h ->
                                        new PanelTelemetriaDAO.EscrituraSimulada(
                                                h.idBus(),
                                                h.referencia(),
                                                h.evento(),
                                                h.minuto(),
                                                h.ubicacion(),
                                                h.estado()))
                        .toList();
        panel.guardarLoteSimulado(sesion, lote, motor.getTiempoActual());
    }

    public CompletableFuture<PanelTelemetriaDAO.Panel> panel() {
        return ejecutar(
                () -> {
                    comprobarSalud();
                    var base =
                            panel.leer(
                                    sesion,
                                    motor.getTiempoActual(),
                                    propiedades.getVentanaMinutos(),
                                    "LLEGADA_BUS",
                                    "DESPACHO",
                                    motor.getEstadoActual().name());
                    Map<String, TelemetriaDAO.AutobusCatalogo> buses = new HashMap<>();
                    catalogo.listarAutobuses().forEach(b -> buses.put(b.id(), b));
                    var detalles = motor.detallesSesion();
                    List<PanelTelemetriaDAO.Bahia> bahias = new ArrayList<>();
                    LinkedHashSet<String> ids = new LinkedHashSet<>();
                    base.ocupacionAndenes().forEach(b -> ids.add(b.idAnden()));
                    ids.addAll(List.of("BAHIA_53A", "BAHIA_53D", "BAHIA_53E", "BAHIA_53J"));
                    for (String id : ids) {
                        List<PanelTelemetriaDAO.Bus> presentes = new ArrayList<>();
                        detalles.entrySet().stream()
                                .filter(e -> id.equals(e.getValue().ubicacion()))
                                .sorted(Map.Entry.comparingByKey())
                                .forEach(
                                        e -> {
                                            var bus = buses.get(e.getKey());
                                            presentes.add(
                                                    new PanelTelemetriaDAO.Bus(
                                                            e.getKey(),
                                                            bus == null ? "" : bus.placa(),
                                                            e.getValue().ramal()));
                                        });
                        // En una sesión nueva el motor conoce también las posiciones vacías.
                        bahias.add(
                                new PanelTelemetriaDAO.Bahia(
                                        id, presentes.size(), true, List.copyOf(presentes)));
                    }
                    return new PanelTelemetriaDAO.Panel(
                            base.tiempoActual(),
                            base.tasaLambda(),
                            base.tasaMu(),
                            List.copyOf(bahias),
                            base.ultimasLecturas(),
                            base.estadoMotor(),
                            base.sesionId(),
                            base.rutas(),
                            base.metricasBahias());
                });
    }

    private TipoEvento normalizarEvento(String evento) {
        if (evento == null) throw new IllegalArgumentException("Evento requerido");
        return switch (evento) {
            case "LLEGADA_BUS", "ASIGNACION_ANDEN", "LLEGADA_A_BAHIA" -> TipoEvento.LLEGADA_BUS;
            case "FIN_DESEMBARQUE" -> TipoEvento.FIN_DESEMBARQUE;
            case "FIN_ABORDAJE", "FIN_INTERCAMBIO_PASAJEROS" -> TipoEvento.FIN_ABORDAJE;
            case "DESPACHO", "SALIDA_DE_ANDEN" -> TipoEvento.DESPACHO;
            default ->
                    throw new IllegalArgumentException(
                            "Evento no permitido; el inicio de abordaje lo decide el motor");
        };
    }

    public CompletableFuture<Map<String, Object>> inyectar(Peticion p) {
        return ejecutar(
                () -> {
                    if (p == null || !sesion.equals(p.sesionId()))
                        throw new IllegalArgumentException(
                                "La sesión cambió; actualiza el simulador");
                    return registrar(
                            p.idAutobus(), p.idAnden(), p.eventoLogico(), p.salidaProgramada());
                });
    }

    private Map<String, Object> registrar(
            String idBus, String anden, String evento, Double salida) {
        comprobarSalud();
        if (confirmados.size() >= 10000)
            throw FalloApi.conflicto(
                    "Límite de 10000 movimientos alcanzado; crea una nueva sesión");
        if (motor.getEstadoActual() != MotorSED.EstadoSimulacion.EJECUTANDO)
            throw new IllegalArgumentException("Inicia la simulación antes de inyectar");
        TipoEvento tipo = normalizarEvento(evento);
        boolean llegada = tipo == TipoEvento.LLEGADA_BUS;
        if (idBus == null) throw new IllegalArgumentException("Selecciona un autobús");
        var bus =
                catalogo.buscarAutobusPorId(idBus)
                        .orElseThrow(() -> new IllegalArgumentException("Autobús inexistente"));
        if ("LLEGADA_A_BAHIA".equals(evento)
                && bus.getRamal() != Ramal.RUTA_53A
                && bus.getRamal() != Ramal.RUTA_53J)
            throw new IllegalArgumentException(
                    "Para este ramal usa LLEGADA_BUS; el traslado a bahía lo decide el motor");
        if ("FIN_INTERCAMBIO_PASAJEROS".equals(evento)
                && !bus.getRamal().esInterfazVialBidireccional())
            throw new IllegalArgumentException(
                    "FIN_INTERCAMBIO_PASAJEROS corresponde a 53-C y 53-K");
        if (!llegada && salida != null)
            throw new IllegalArgumentException("La salida programada solo se fija al llegar");
        if (anden == null || anden.isBlank()) {
            if (llegada) throw new IllegalArgumentException("Selecciona la referencia de llegada");
            anden = motor.referenciaSesion(idBus);
        }
        if (anden == null)
            throw new IllegalArgumentException("La unidad no tiene un recorrido activo");
        int lector =
                catalogo.buscarIdLectorPorAnden(anden)
                        .orElseThrow(
                                () ->
                                        new IllegalArgumentException(
                                                "Referencia de lector inexistente"));
        CatalogoAndenes.validar(bus.getRamal().name(), lector);
        double minuto = motor.getTiempoActual();
        Movimiento m =
                new Movimiento(
                        bus.getId(),
                        bus.getPlaca(),
                        bus.getRamal(),
                        bus.getCapacidad(),
                        Integer.toString(lector),
                        tipo,
                        salida,
                        minuto);
        try {
            motor.procesarRegistroSesion(m.crearUnidad(), m.lector(), m.tipo(), m.salida());
            persistirHitos();
            confirmados.add(m);
        } catch (RuntimeException ex) {
            restaurarMotor(minuto, ex);
            throw ex;
        }
        var respuesta = estadoActual();
        respuesta.put("andenSolicitado", anden);
        respuesta.put("andenAsignado", motor.ubicacionesSesion().getOrDefault(idBus, ""));
        return respuesta;
    }

    private void restaurarMotor(double minuto, RuntimeException original) {
        motor.close();
        MotorSED recuperado = nuevoMotor();
        try {
            recuperado.cambiarEstado(MotorSED.EstadoSimulacion.EJECUTANDO);
            for (Movimiento m : confirmados) {
                recuperado.ejecutarSimulacion(m.minuto());
                recuperado.procesarRegistroSesion(
                        m.crearUnidad(), m.lector(), m.tipo(), m.salida());
                recuperado.consumirHitosSesion();
            }
            recuperado.ejecutarSimulacion(minuto);
            recuperado.consumirHitosSesion();
            motor = recuperado;
        } catch (RuntimeException ex) {
            recuperado.close();
            motor = nuevoMotor();
            requiereReinicio = true;
            original.addSuppressed(ex);
            throw new IllegalStateException(
                    "No se pudo restaurar el motor; crea una nueva sesión", original);
        }
    }

    public CompletableFuture<Void> rafaga() {
        return ejecutar(
                () -> {
                    comprobarSalud();
                    if (motor.getEstadoActual() != MotorSED.EstadoSimulacion.EJECUTANDO)
                        return null;
                    var buses = catalogo.listarAutobuses();
                    if (buses.isEmpty()) return null;
                    var random = ThreadLocalRandom.current();
                    var bus = buses.get(random.nextInt(buses.size()));
                    String estado = motor.estadosUnidadesSesion().get(bus.id());
                    if (estado != null && !estado.equals("DESPACHADO")) {
                        var acciones = accionesDisponibles().get(bus.id());
                        if (!acciones.isEmpty()) registrar(bus.id(), null, acciones.get(0), null);
                    } else {
                        var permitidos =
                                catalogo.listarAndenes().stream()
                                        .filter(
                                                a ->
                                                        CatalogoAndenes.permite(
                                                                bus.ramal(), a.idLector()))
                                        .toList();
                        if (!permitidos.isEmpty())
                            registrar(
                                    bus.id(),
                                    permitidos.get(random.nextInt(permitidos.size())).idAnden(),
                                    "LLEGADA_BUS",
                                    null);
                    }
                    return null;
                });
    }

    @PreDestroy
    public void close() {
        tareas.close();
        motor.close();
    }
}
