package com.sotransco.telemetria.simulacion.dominio;

import com.sotransco.telemetria.operacion.dominio.Autobus;
import com.sotransco.telemetria.operacion.dominio.ConfiguracionOperacion;
import com.sotransco.telemetria.operacion.dominio.EstadoOperativo;
import com.sotransco.telemetria.operacion.dominio.Ramal;

import java.util.*;

/** Reglas físicas de la sesión. Se utiliza únicamente bajo el lock de MotorSED. */
public final class OperacionSesion {
    public record Hito(
            String idBus,
            String referencia,
            String ubicacion,
            String estado,
            String evento,
            double minuto) {}

    public record Detalle(
            String ramal,
            String estado,
            String ubicacion,
            String referencia,
            double salidaProgramada,
            Double descansoHasta) {}

    private final Map<String, List<String>> POSICIONES = new LinkedHashMap<>();
    private final Map<String, String> POR_LECTOR = new LinkedHashMap<>();
    private final Map<String, ConfiguracionOperacion.Punto> puntos = new LinkedHashMap<>();

    private static final class Unidad {
        final Autobus bus;
        final String grupo;
        final double salida;
        String referencia;
        String ubicacion;
        Double llamada;
        EstadoOperativo faseAlAsignar;
        // Una lectura de llegada identifica una posición física concreta.
        // Al regresar de descanso, null permite asignar cualquiera del grupo.
        String posicionRequerida;

        Unidad(Autobus bus, String grupo, String referencia, double salida) {
            this.bus = bus;
            this.grupo = grupo;
            this.referencia = referencia;
            this.salida = salida;
        }
    }

    private final double umbral;
    private final double salidaTrasLlegada;
    private final LinkedHashMap<String, Unidad> unidades = new LinkedHashMap<>();
    private final Map<String, Deque<String>> colas = new LinkedHashMap<>();
    private final List<Hito> pendientes = new ArrayList<>();
    private final List<String> bitacora = new ArrayList<>();
    private double reloj;

    public OperacionSesion(double umbral, double salidaTrasLlegada) {
        this(ConfiguracionOperacion.predeterminada(umbral, salidaTrasLlegada));
    }

    public OperacionSesion(ConfiguracionOperacion config) {
        if (!Double.isFinite(config.umbral())
                || config.umbral() < 0
                || !Double.isFinite(config.desfase())
                || config.desfase() <= 0)
            throw new IllegalArgumentException("Configuración temporal inválida");
        this.umbral = config.umbral();
        this.salidaTrasLlegada = config.desfase();
        for (String grupo : List.of("D", "TANDEM", "A", "J", "IDA", "REGRESO")) {
            POSICIONES.put(grupo, new ArrayList<>());
            colas.put(grupo, new ArrayDeque<>());
        }
        for (var punto : config.puntos()) {
            if (!POSICIONES.containsKey(punto.grupo()))
                throw new IllegalArgumentException("Grupo no reconocido");
            POSICIONES.get(punto.grupo()).add(punto.codigo());
            POR_LECTOR.put(Integer.toString(punto.lector()), punto.codigo());
            puntos.put(punto.codigo(), punto);
        }
    }

    public Map<String, Integer> capacidades() {
        Map<String, Integer> r = new LinkedHashMap<>();
        puntos.forEach((codigo, p) -> r.put(codigo, p.capacidad()));
        return Map.copyOf(r);
    }

    public void registrarEstadoInicial(
            String id,
            String placa,
            Ramal ramal,
            int capacidad,
            String referencia,
            String ubicacion,
            EstadoOperativo estado,
            double salidaProgramada) {
        if (id == null || id.isBlank() || unidades.containsKey(id))
            throw new IllegalArgumentException(
                    "La unidad inicial debe tener un identificador único");
        if (ramal == null
                || estado == null
                || !Double.isFinite(salidaProgramada)
                || salidaProgramada < 0)
            throw new IllegalArgumentException("Estado inicial inválido");
        String punto = ubicacion != null && puntos.containsKey(ubicacion) ? ubicacion : referencia;
        String grupo =
                punto != null && puntos.containsKey(punto)
                        ? grupo(ramal, punto)
                        : grupoPorRamal(ramal);
        String posicion = ubicacion == null || ubicacion.isBlank() ? "FUERA" : ubicacion;
        if (!posicion.equals("FUERA")
                && !posicion.startsWith("BAHIA_")
                && !puntos.containsKey(posicion))
            throw new IllegalArgumentException("Ubicación inicial no reconocida: " + posicion);
        Autobus bus =
                new Autobus(id, placa == null || placa.isBlank() ? id : placa, ramal, capacidad);
        Unidad u = new Unidad(bus, grupo, punto, salidaProgramada);
        u.referencia = punto;
        u.ubicacion = posicion;
        bus.setEstado(estado);
        unidades.put(id, u);
        if (estado == EstadoOperativo.EN_ESPERA_ANDEN) {
            u.faseAlAsignar = EstadoOperativo.ABORDANDO;
            colas.get(grupo).addLast(id);
        }
    }

    public void procesar(Evento evento, Double salidaProgramada) {
        double minuto = evento.getTiempoEjecucion();
        avanzar(minuto);
        Autobus bus = evento.getAutobusInvolucrado().orElseThrow();
        String referencia = POR_LECTOR.get(evento.getIdLector().orElse(""));
        if (referencia == null) throw new IllegalArgumentException("Lector no configurado");
        if (evento.getTipo() == TipoEvento.LLEGADA_BUS) {
            llegada(bus, referencia, salidaProgramada, minuto);
            return;
        }
        Unidad u = unidades.get(bus.getId());
        if (u == null || u.bus.getEstado() == EstadoOperativo.DESPACHADO)
            throw new IllegalArgumentException("La unidad no tiene un recorrido activo");
        if (!referencia.equals(u.referencia))
            throw new IllegalArgumentException(
                    "Selecciona la referencia actual de la unidad: " + u.referencia);
        switch (evento.getTipo()) {
            case FIN_DESEMBARQUE -> finDesembarque(u, minuto);
            case FIN_ABORDAJE -> {
                if (u.bus.getEstado() != EstadoOperativo.ABORDANDO
                        && u.bus.getEstado() != EstadoOperativo.ABORDANDO_Y_DESEMBARCANDO)
                    throw new IllegalArgumentException(
                            "La unidad aún no está atendiendo pasajeros para salida");
                String cierre =
                        u.bus.getEstado() == EstadoOperativo.ABORDANDO_Y_DESEMBARCANDO
                                ? "FIN_INTERCAMBIO_PASAJEROS"
                                : "FIN_ABORDAJE";
                u.bus.setEstado(EstadoOperativo.LISTO_PARA_DESPACHO);
                emitir(u, cierre, minuto);
            }
            case DESPACHO -> {
                exigir(u, EstadoOperativo.LISTO_PARA_DESPACHO);
                String anterior = u.ubicacion;
                if (!POSICIONES.get(u.grupo).contains(anterior))
                    throw new IllegalArgumentException(
                            "La unidad no ocupa una posición de servicio");
                u.bus.setEstado(EstadoOperativo.DESPACHADO);
                emitir(u, "DESPACHO", minuto);
                u.ubicacion = "FUERA";
                u.llamada = null;
                atender(u.grupo, minuto);
            }
            default -> throw new IllegalArgumentException("Evento no permitido en el ciclo actual");
        }
    }

    private void llegada(Autobus bus, String referencia, Double salidaProgramada, double minuto) {
        Unidad anterior = unidades.get(bus.getId());
        if (anterior != null && anterior.bus.getEstado() != EstadoOperativo.DESPACHADO)
            throw new IllegalArgumentException("La unidad ya tiene un recorrido activo");
        String grupo = grupo(bus.getRamal(), referencia);
        double salida = salidaProgramada == null ? minuto + salidaTrasLlegada : salidaProgramada;
        if (!Double.isFinite(salida) || salida < 0)
            throw new IllegalArgumentException(
                    "Salida programada inválida: usa minutos del reloj simulado");
        Unidad u = new Unidad(bus, grupo, referencia, salida);
        unidades.remove(bus.getId());
        unidades.put(bus.getId(), u);
        if (bus.getRamal() == Ramal.RUTA_53A || bus.getRamal() == Ramal.RUTA_53J) {
            u.ubicacion = bahia(u);
            bus.setEstado(EstadoOperativo.DESEMBARCANDO);
            emitir(u, "LLEGADA_BUS", minuto);
        } else {
            u.posicionRequerida = referencia;
            u.ubicacion = "FILA_" + grupo;
            bus.setEstado(EstadoOperativo.EN_ESPERA_ANDEN);
            emitir(u, "LLEGADA_BUS", minuto);
            EstadoOperativo fase =
                    bus.getRamal().esInterfazVialBidireccional()
                            ? EstadoOperativo.ABORDANDO_Y_DESEMBARCANDO
                            : bus.getRamal() == Ramal.RUTA_53G
                                    ? EstadoOperativo.ABORDANDO
                                    : EstadoOperativo.DESEMBARCANDO;
            encolar(u, fase, minuto);
            atender(grupo, minuto);
        }
    }

    private String grupo(Ramal ramal, String referencia) {
        var punto = puntos.get(referencia);
        if (punto == null || !punto.ramales().contains(ramal.name()))
            throw new IllegalArgumentException("Ramal incompatible con la referencia seleccionada");
        return punto.grupo();
    }

    private String grupoPorRamal(Ramal ramal) {
        return switch (ramal) {
            case RUTA_53D -> "D";
            case RUTA_53E, RUTA_53G -> "TANDEM";
            case RUTA_53A -> "A";
            case RUTA_53J -> "J";
            case RUTA_53C -> "IDA";
            case RUTA_53K -> "REGRESO";
        };
    }

    private void finDesembarque(Unidad u, double minuto) {
        exigir(u, EstadoOperativo.DESEMBARCANDO);
        emitir(u, "FIN_DESEMBARQUE", minuto);
        boolean conservaAnden =
                u.bus.getRamal() == Ramal.RUTA_53D || u.bus.getRamal() == Ramal.RUTA_53E;
        double restante = u.salida - minuto;
        if (conservaAnden && restante <= umbral) {
            u.bus.setEstado(EstadoOperativo.ABORDANDO);
            emitir(u, "INICIO_ABORDAJE_DIRECTO", minuto);
            return;
        }
        String anterior = u.ubicacion;
        u.posicionRequerida = null;
        u.ubicacion = bahia(u);
        if (restante > umbral) {
            u.bus.setEstado(EstadoOperativo.DESCANSANDO);
            u.llamada = u.salida - umbral;
            emitir(u, "INICIO_DESCANSO", minuto);
        } else {
            encolar(u, EstadoOperativo.ABORDANDO, minuto);
        }
        if (POSICIONES.get(u.grupo).contains(anterior)) {
            // No se confunde liberar el lugar de desembarque con despachar el recorrido.
            emitirEn(u, "LIBERACION_ANDEN", minuto, anterior);
        }
        atender(u.grupo, minuto);
    }

    private void encolar(Unidad u, EstadoOperativo fase, double minuto) {
        u.faseAlAsignar = fase;
        u.llamada = null;
        u.bus.setEstado(EstadoOperativo.EN_ESPERA_ANDEN);
        colas.get(u.grupo).addLast(u.bus.getId());
        emitir(u, "EN_ESPERA_ANDEN", minuto);
    }

    private void atender(String grupo, double minuto) {
        for (String posicion : POSICIONES.get(grupo)) {
            long ocupacion =
                    unidades.values().stream().filter(u -> posicion.equals(u.ubicacion)).count();
            int cupos = puntos.get(posicion).capacidad() - (int) ocupacion;
            for (int plaza = 0; plaza < cupos; plaza++) {
                // FIFO entre solicitudes compatibles con esta posición. Una llegada
                // detectada en 53D-D no se traslada a 53D-I por estar esta libre.
                String id = null;
                for (String candidato : colas.get(grupo)) {
                    Unidad pendiente = unidades.get(candidato);
                    if (pendiente.posicionRequerida == null
                            || pendiente.posicionRequerida.equals(posicion)) {
                        id = candidato;
                        break;
                    }
                }
                if (id == null) continue;
                colas.get(grupo).removeFirstOccurrence(id);
                Unidad u = unidades.get(id);
                u.ubicacion = posicion;
                u.referencia = posicion;
                u.bus.setEstado(u.faseAlAsignar);
                emitir(u, "ASIGNACION_ANDEN", minuto);
                if (u.faseAlAsignar == EstadoOperativo.ABORDANDO)
                    emitir(u, "INICIO_ABORDAJE", minuto);
                else if (u.faseAlAsignar == EstadoOperativo.ABORDANDO_Y_DESEMBARCANDO)
                    emitir(u, "INICIO_INTERCAMBIO_PASAJEROS", minuto);
            }
        }
    }

    /** Ejecuta las llamadas al terminar descanso, en orden de tiempo y llegada. */
    public void avanzar(double minuto) {
        if (!Double.isFinite(minuto) || minuto < reloj)
            throw new IllegalArgumentException("El reloj operativo no puede retroceder");
        while (true) {
            Unidad proxima = null;
            for (Unidad u : unidades.values()) {
                if (u.llamada != null
                        && u.llamada <= minuto
                        && (proxima == null || u.llamada < proxima.llamada)) proxima = u;
            }
            if (proxima == null) break;
            double instante = proxima.llamada;
            proxima.bus.setEstado(EstadoOperativo.EN_ESPERA_ANDEN);
            emitir(proxima, "FIN_DESCANSO", instante);
            encolar(proxima, EstadoOperativo.ABORDANDO, instante);
            atender(proxima.grupo, instante);
        }
        reloj = minuto;
    }

    private void exigir(Unidad u, EstadoOperativo requerido) {
        if (u.bus.getEstado() != requerido)
            throw new IllegalArgumentException(
                    "Estado actual: " + u.bus.getEstado() + "; se requiere " + requerido);
    }

    private String bahia(Unidad u) {
        return "BAHIA_" + u.bus.getRamal().name().substring(5);
    }

    private void emitir(Unidad u, String evento, double minuto) {
        emitirEn(u, evento, minuto, u.ubicacion);
    }

    private void emitirEn(Unidad u, String evento, double minuto, String ubicacion) {
        Hito h =
                new Hito(
                        u.bus.getId(),
                        u.referencia,
                        ubicacion,
                        u.bus.getEstado().name(),
                        evento,
                        minuto);
        pendientes.add(h);
        if (bitacora.size() >= 100) bitacora.removeFirst();
        bitacora.add(
                "["
                        + evento
                        + "][t="
                        + minuto
                        + "]["
                        + h.idBus()
                        + "]["
                        + ubicacion
                        + "]["
                        + h.estado()
                        + "]");
    }

    public List<Hito> consumirHitos() {
        List<Hito> copia = List.copyOf(pendientes);
        pendientes.clear();
        return copia;
    }

    public List<String> bitacora() {
        return List.copyOf(bitacora);
    }

    public Map<String, String> estados() {
        Map<String, String> r = new LinkedHashMap<>();
        unidades.forEach((id, u) -> r.put(id, u.bus.getEstado().name()));
        return Map.copyOf(r);
    }

    public Map<String, String> posiciones() {
        Map<String, String> r = new LinkedHashMap<>();
        unidades.forEach(
                (id, u) -> {
                    if (POSICIONES.get(u.grupo).contains(u.ubicacion)) r.put(id, u.ubicacion);
                });
        return Map.copyOf(r);
    }

    public Map<String, Detalle> detalles() {
        Map<String, Detalle> r = new LinkedHashMap<>();
        unidades.forEach(
                (id, u) ->
                        r.put(
                                id,
                                new Detalle(
                                        u.bus.getRamal().name(),
                                        u.bus.getEstado().name(),
                                        u.ubicacion,
                                        u.referencia,
                                        u.salida,
                                        u.llamada)));
        return Map.copyOf(r);
    }

    public Map<String, List<String>> colas() {
        Map<String, List<String>> r = new LinkedHashMap<>();
        colas.forEach((g, q) -> r.put(g, List.copyOf(q)));
        return Map.copyOf(r);
    }

    public String referencia(String id) {
        Unidad u = unidades.get(id);
        return u == null ? null : u.referencia;
    }
}
