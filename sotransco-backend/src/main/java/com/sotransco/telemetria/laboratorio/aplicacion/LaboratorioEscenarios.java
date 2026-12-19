package com.sotransco.telemetria.laboratorio.aplicacion;

import com.sotransco.telemetria.operacion.dominio.Autobus;
import com.sotransco.telemetria.operacion.dominio.ConfiguracionOperacion;
import com.sotransco.telemetria.operacion.dominio.EstadoOperativo;
import com.sotransco.telemetria.operacion.dominio.Ramal;
import com.sotransco.telemetria.simulacion.dominio.Evento;
import com.sotransco.telemetria.simulacion.dominio.OperacionSesion;
import com.sotransco.telemetria.simulacion.dominio.TipoEvento;
import com.sotransco.telemetria.web.FalloApi;

import org.springframework.stereotype.Service;

import java.util.*;

/** Ejecuciones locales al request: no escribe bitácoras ni modifica la sesión compartida. */
@Service
public class LaboratorioEscenarios {
    public record Viaje(
            String id,
            String ramal,
            String entrada,
            double llegada,
            double salidaProgramada,
            double desembarque,
            double abordaje,
            double intercambio) {}

    public record IntercambioExterior(
            String recorridoId,
            String ramal,
            String sentido,
            String uidTag,
            int idLector,
            double inicioRelativoMinutos,
            double finRelativoMinutos,
            double duracionSegundos) {}

    public record EstadoInicial(
            String id,
            String placa,
            String ramal,
            int capacidad,
            String referencia,
            String ubicacion,
            String estado,
            double salidaProgramada) {}

    public record Caso(
            String nombre,
            String procedencia,
            double horizonte,
            double umbral,
            List<ConfiguracionOperacion.Punto> puntos,
            List<Viaje> viajes,
            List<EstadoInicial> estadoInicial,
            List<IntercambioExterior> intercambiosExteriores) {
        public Caso(
                String nombre,
                String procedencia,
                double horizonte,
                double umbral,
                List<ConfiguracionOperacion.Punto> puntos,
                List<Viaje> viajes) {
            this(nombre, procedencia, horizonte, umbral, puntos, viajes, List.of(), List.of());
        }

        public Caso(
                String nombre,
                String procedencia,
                double horizonte,
                double umbral,
                List<ConfiguracionOperacion.Punto> puntos,
                List<Viaje> viajes,
                List<EstadoInicial> estadoInicial) {
            this(nombre, procedencia, horizonte, umbral, puntos, viajes, estadoInicial, List.of());
        }
    }

    public record Paso(
            double minuto,
            Map<String, OperacionSesion.Detalle> unidades,
            Map<String, List<String>> colas,
            List<OperacionSesion.Hito> eventos) {}

    public record Resultado(
            int version,
            Caso caso,
            List<Paso> pasos,
            Map<String, Object> resumen,
            List<Map<String, Object>> porViaje,
            List<Map<String, Object>> ocupacion) {}

    private record Pendiente(double t, int prioridad, long orden, String id, TipoEvento tipo) {}

    private static final class Medida {
        double espera, descanso, posicion;
        Double salida;
    }

    private static double numero(double x, double min, double max, String campo) {
        if (!Double.isFinite(x) || x < min || x > max)
            throw FalloApi.invalido(campo + " fuera de rango");
        return x;
    }

    private static void texto(String s, int max, String campo) {
        if (s == null || s.isBlank() || s.length() > max)
            throw FalloApi.invalido(campo + " requerido; máximo " + max);
    }

    private Caso validar(Caso c) {
        if (c == null) throw FalloApi.invalido("Caso requerido");
        texto(c.nombre(), 120, "nombre");
        texto(c.procedencia(), 500, "procedencia");
        numero(c.horizonte(), 1, 1440, "horizonte");
        numero(c.umbral(), 0, 120, "umbral");
        if (c.puntos() == null || c.puntos().isEmpty() || c.puntos().size() > 40)
            throw FalloApi.invalido("Se requieren 1–40 posiciones");
        List<Viaje> viajesEntrada = c.viajes() == null ? List.of() : c.viajes();
        List<IntercambioExterior> exterioresEntrada =
                c.intercambiosExteriores() == null ? List.of() : c.intercambiosExteriores();
        if (viajesEntrada.size() > 2000) throw FalloApi.invalido("Demasiados viajes");
        if (exterioresEntrada.size() > 2000)
            throw FalloApi.invalido("Demasiados intercambios exteriores");
        if (viajesEntrada.isEmpty() && exterioresEntrada.isEmpty())
            throw FalloApi.invalido("Se requiere al menos un viaje o intercambio exterior");
        List<EstadoInicial> estadoInicialEntrada =
                c.estadoInicial() == null ? List.of() : c.estadoInicial();
        if (estadoInicialEntrada.size() > 200) throw FalloApi.invalido("Estado inicial inválido");
        Set<String> codigos = new HashSet<>(), internos = new HashSet<>(), ids = new HashSet<>();
        Set<Integer> lectores = new HashSet<>();
        List<ConfiguracionOperacion.Punto> puntos = new ArrayList<>();
        for (var p : c.puntos()) {
            if (p == null) throw FalloApi.invalido("Posición nula");
            texto(p.codigo(), 60, "codigo de posición");
            texto(p.idInterno(), 100, "idInterno");
            if (!codigos.add(p.codigo())
                    || !internos.add(p.idInterno())
                    || !lectores.add(p.lector()))
                throw FalloApi.invalido("Posiciones o lectores repetidos");
            if (p.codigo().toUpperCase(Locale.ROOT).startsWith("BAHIA_")
                    || p.codigo().toUpperCase(Locale.ROOT).startsWith("FILA_")
                    || p.codigo().equalsIgnoreCase("FUERA"))
                throw FalloApi.invalido("Código de posición reservado");
            if (p.lector() < 1 || p.lector() > 65535 || p.capacidad() < 1 || p.capacidad() > 100)
                throw FalloApi.invalido("Lector o capacidad inválidos");
            var permitidos =
                    ConfiguracionOperacion.ramalesGrupo(p.grupo() == null ? "" : p.grupo());
            if (p.ramales() == null
                    || p.ramales().isEmpty()
                    || p.ramales().stream().anyMatch(Objects::isNull)
                    || !permitidos.containsAll(p.ramales()))
                throw FalloApi.invalido("Rutas incompatibles con grupo");
            puntos.add(
                    new ConfiguracionOperacion.Punto(
                            p.idInterno(),
                            p.codigo(),
                            p.lector(),
                            p.grupo(),
                            p.capacidad(),
                            Set.copyOf(p.ramales())));
        }
        for (var p : puntos)
            for (var q : puntos)
                if (p.grupo().equals(q.grupo()) && !p.ramales().equals(q.ramales()))
                    throw FalloApi.invalido(
                            "Este laboratorio requiere las mismas rutas habilitadas en las"
                                    + " posiciones de cada grupo");
        for (var v : viajesEntrada) {
            if (v == null) throw FalloApi.invalido("Viaje nulo");
            texto(v.id(), 60, "id del viaje");
            if (!ids.add(v.id())) throw FalloApi.invalido("ID de viaje repetido");
            try {
                Ramal.valueOf(v.ramal());
            } catch (Exception e) {
                throw FalloApi.invalido("Ruta no reconocida");
            }
            var punto =
                    puntos.stream()
                            .filter(p -> p.codigo().equals(v.entrada()))
                            .findFirst()
                            .orElseThrow(
                                    () -> FalloApi.invalido("Entrada inexistente: " + v.entrada()));
            if (!punto.ramales().contains(v.ramal()))
                throw FalloApi.invalido("Entrada incompatible con ruta");
            numero(v.llegada(), 0, c.horizonte(), "llegada");
            numero(v.salidaProgramada(), v.llegada(), 2880, "salida programada");
            numero(v.desembarque(), 0.01, 120, "desembarque");
            numero(v.abordaje(), 0.01, 120, "abordaje");
            numero(v.intercambio(), 0.01, 120, "intercambio");
        }
        for (var x : exterioresEntrada) {
            if (x == null) throw FalloApi.invalido("Intercambio exterior nulo");
            texto(x.recorridoId(), 100, "recorridoId exterior");
            texto(x.ramal(), 30, "ramal exterior");
            if (!"RUTA_53C".equals(x.ramal()) || !Set.of("IDA", "REGRESO").contains(x.sentido()))
                throw FalloApi.invalido(
                        "El intercambio exterior requiere RUTA_53C y sentido IDA o REGRESO");
            texto(x.uidTag(), 100, "uidTag exterior");
            var punto =
                    puntos.stream()
                            .filter(p -> p.lector() == x.idLector())
                            .findFirst()
                            .orElseThrow(
                                    () ->
                                            FalloApi.invalido(
                                                    "Lector exterior inexistente: "
                                                            + x.idLector()));
            if (!punto.ramales().contains(x.ramal()) || !punto.grupo().equals(x.sentido()))
                throw FalloApi.invalido("Lector exterior incompatible con sentido");
            numero(x.inicioRelativoMinutos(), 0, c.horizonte(), "inicio exterior");
            numero(
                    x.finRelativoMinutos(),
                    x.inicioRelativoMinutos(),
                    c.horizonte() + 120,
                    "fin exterior");
            numero(x.duracionSegundos(), 0.001, 7200, "duración exterior");
            if (Math.abs(
                            (x.finRelativoMinutos() - x.inicioRelativoMinutos()) * 60
                                    - x.duracionSegundos())
                    > 0.01)
                throw FalloApi.invalido("La duración exterior no coincide con inicio y fin");
        }
        Set<String> iniciales = new HashSet<>();
        for (var e : estadoInicialEntrada) {
            if (e == null || e.id() == null || e.id().isBlank() || !iniciales.add(e.id()))
                throw FalloApi.invalido("Unidades iniciales repetidas o inválidas");
            Ramal ramal;
            try {
                ramal = Ramal.valueOf(e.ramal());
            } catch (Exception ex) {
                throw FalloApi.invalido("Ruta del estado inicial no reconocida");
            }
            if (e.capacidad() < 1
                    || e.capacidad() > 100
                    || e.salidaProgramada() < 0
                    || !Double.isFinite(e.salidaProgramada()))
                throw FalloApi.invalido("Estado inicial fuera de rango");
            try {
                EstadoOperativo.valueOf(e.estado());
            } catch (Exception ex) {
                throw FalloApi.invalido("Estado operativo inicial no reconocido");
            }
            if (e.ubicacion() == null || e.ubicacion().isBlank())
                throw FalloApi.invalido("Ubicación inicial requerida");
        }
        return new Caso(
                c.nombre(),
                c.procedencia(),
                c.horizonte(),
                c.umbral(),
                List.copyOf(puntos),
                List.copyOf(viajesEntrada),
                List.copyOf(estadoInicialEntrada),
                List.copyOf(exterioresEntrada));
    }

    public Resultado ejecutar(Caso peticion) {
        Caso c = validar(peticion);
        if (!c.intercambiosExteriores().isEmpty()) return ejecutarExteriores(c);
        OperacionSesion motor =
                new OperacionSesion(new ConfiguracionOperacion(c.umbral(), 15, c.puntos()));
        Map<String, Viaje> viajes = new LinkedHashMap<>();
        Map<String, Autobus> buses = new HashMap<>();
        Map<String, Medida> medidas = new LinkedHashMap<>();
        Map<String, Integer> lectores = new HashMap<>();
        Map<String, Double> usos = new LinkedHashMap<>();
        c.puntos()
                .forEach(
                        p -> {
                            lectores.put(p.codigo(), p.lector());
                            usos.put(p.codigo(), 0.0);
                        });
        for (var inicial : c.estadoInicial()) {
            motor.registrarEstadoInicial(
                    inicial.id(),
                    inicial.placa(),
                    Ramal.valueOf(inicial.ramal()),
                    inicial.capacidad(),
                    inicial.referencia(),
                    inicial.ubicacion(),
                    EstadoOperativo.valueOf(inicial.estado()),
                    inicial.salidaProgramada());
        }
        var agenda =
                new PriorityQueue<Pendiente>(
                        Comparator.comparingDouble(Pendiente::t)
                                .thenComparingInt(Pendiente::prioridad)
                                .thenComparingLong(Pendiente::orden));
        long secuencia = 0;
        for (var v : c.viajes()) {
            viajes.put(v.id(), v);
            buses.put(v.id(), new Autobus(v.id(), "ESC-" + v.id(), Ramal.valueOf(v.ramal()), 40));
            medidas.put(v.id(), new Medida());
            agenda.add(new Pendiente(v.llegada(), 2, secuencia++, v.id(), TipoEvento.LLEGADA_BUS));
        }
        List<Paso> pasos = new ArrayList<>();
        pasos.add(new Paso(0, motor.detalles(), motor.colas(), motor.consumirHitos()));
        Map<String, String> anteriores = new HashMap<>();
        double reloj = 0;
        int maxCola = 0;
        for (int iter = 0; iter < 2000; iter++) {
            double siguiente = agenda.isEmpty() ? Double.POSITIVE_INFINITY : agenda.peek().t();
            for (var d : motor.detalles().values())
                if (d.descansoHasta() != null) siguiente = Math.min(siguiente, d.descansoHasta());
            if (siguiente > c.horizonte()) break;
            acumular(motor, medidas, usos, siguiente - reloj);
            reloj = siguiente;
            motor.avanzar(reloj);
            // Las llamadas de descanso se procesan antes de los eventos de agenda a igual minuto.
            var hitos = new ArrayList<>(motor.consumirHitos());
            if (!agenda.isEmpty() && agenda.peek().t() == reloj) {
                var e = agenda.remove();
                var v = viajes.get(e.id());
                String ref =
                        e.tipo() == TipoEvento.LLEGADA_BUS ? v.entrada() : motor.referencia(e.id());
                motor.procesar(
                        new Evento(
                                e.tipo(),
                                reloj,
                                buses.get(e.id()),
                                String.valueOf(lectores.get(ref)),
                                0),
                        e.tipo() == TipoEvento.LLEGADA_BUS ? v.salidaProgramada() : null);
                hitos.addAll(motor.consumirHitos());
            }
            var detalles = motor.detalles();
            // El orden del programa resuelve empates, no el orden de un Map inmutable.
            for (String id : viajes.keySet()) {
                var d = detalles.get(id);
                if (d == null) continue;
                var v = viajes.get(id);
                if (Objects.equals(anteriores.put(id, d.estado()), d.estado())) continue;
                switch (d.estado()) {
                    case "DESEMBARCANDO" ->
                            agenda.add(
                                    new Pendiente(
                                            reloj + v.desembarque(),
                                            0,
                                            secuencia++,
                                            id,
                                            TipoEvento.FIN_DESEMBARQUE));
                    case "ABORDANDO" ->
                            agenda.add(
                                    new Pendiente(
                                            reloj + v.abordaje(),
                                            0,
                                            secuencia++,
                                            id,
                                            TipoEvento.FIN_ABORDAJE));
                    case "ABORDANDO_Y_DESEMBARCANDO" ->
                            agenda.add(
                                    new Pendiente(
                                            reloj + v.intercambio(),
                                            0,
                                            secuencia++,
                                            id,
                                            TipoEvento.FIN_ABORDAJE));
                    case "LISTO_PARA_DESPACHO" ->
                            agenda.add(
                                    new Pendiente(
                                            Math.max(reloj, v.salidaProgramada()),
                                            1,
                                            secuencia++,
                                            id,
                                            TipoEvento.DESPACHO));
                    case "DESPACHADO" -> medidas.get(id).salida = reloj;
                    default -> {}
                }
            }
            maxCola = Math.max(maxCola, motor.colas().values().stream().mapToInt(List::size).sum());
            pasos.add(new Paso(reloj, motor.detalles(), motor.colas(), List.copyOf(hitos)));
            if (iter == 1999) throw FalloApi.invalido("El caso excedió el límite de eventos");
        }
        acumular(motor, medidas, usos, c.horizonte() - reloj);
        pasos.add(new Paso(c.horizonte(), motor.detalles(), motor.colas(), List.of()));
        List<Map<String, Object>> filas = new ArrayList<>();
        double esperaCompleta = 0, retraso = 0, permanencia = 0, maxRetraso = 0;
        int cerrados = 0;
        for (var v : c.viajes()) {
            var m = medidas.get(v.id());
            Map<String, Object> f = new LinkedHashMap<>();
            f.put("id", v.id());
            f.put("ramal", v.ramal());
            f.put("esperaAcumulada", m.espera);
            f.put("descansoAcumulado", m.descanso);
            f.put("tiempoEnPosicion", m.posicion);
            f.put("salidaReal", m.salida);
            f.put(
                    "retrasoSalida",
                    m.salida == null ? null : Math.max(0, m.salida - v.salidaProgramada()));
            f.put("completo", m.salida != null);
            filas.add(f);
            if (m.salida != null) {
                cerrados++;
                esperaCompleta += m.espera;
                double demora = Math.max(0, m.salida - v.salidaProgramada());
                retraso += demora;
                maxRetraso = Math.max(maxRetraso, demora);
                permanencia += m.salida - v.llegada();
            }
        }
        Map<String, Object> resumen = new LinkedHashMap<>();
        resumen.put("llegadas", c.viajes().size());
        resumen.put("despachos", cerrados);
        resumen.put("abiertos", c.viajes().size() - cerrados);
        resumen.put("esperaMediaCompletos", cerrados == 0 ? null : esperaCompleta / cerrados);
        resumen.put("retrasoMedioSalida", cerrados == 0 ? null : retraso / cerrados);
        resumen.put("retrasoMaximoSalida", cerrados == 0 ? null : maxRetraso);
        resumen.put("permanenciaMediaCompletos", cerrados == 0 ? null : permanencia / cerrados);
        resumen.put("maxColaTotal", maxCola);
        List<Map<String, Object>> ocupacion = new ArrayList<>();
        for (var p : c.puntos())
            ocupacion.add(
                    Map.of(
                            "posicion",
                            p.codigo(),
                            "minutosUnidad",
                            usos.get(p.codigo()),
                            "utilizacion",
                            usos.get(p.codigo()) / (c.horizonte() * p.capacidad())));
        return new Resultado(1, c, List.copyOf(pasos), resumen, filas, ocupacion);
    }

    private Resultado ejecutarExteriores(Caso c) {
        Map<Integer, ConfiguracionOperacion.Punto> puntos =
                c.puntos().stream()
                        .collect(
                                java.util.stream.Collectors.toMap(
                                        ConfiguracionOperacion.Punto::lector, p -> p));
        Map<Integer, List<Double>> ocupados = new HashMap<>();
        Map<Integer, Double> uso = new LinkedHashMap<>();
        puntos.keySet().forEach(k -> uso.put(k, 0.0));
        List<IntercambioExterior> entradas = new ArrayList<>(c.intercambiosExteriores());
        entradas.sort(
                Comparator.comparingDouble(IntercambioExterior::inicioRelativoMinutos)
                        .thenComparing(IntercambioExterior::recorridoId));
        List<Map<String, Object>> filas = new ArrayList<>();
        List<Map<String, Object>> limites = new ArrayList<>();
        double maxFin = 0, maxCola = 0, sumaDuracion = 0;
        for (var x : entradas) {
            var activos = ocupados.computeIfAbsent(x.idLector(), k -> new ArrayList<>());
            double inicio = x.inicioRelativoMinutos();
            while (true) {
                for (var it = activos.iterator(); it.hasNext(); )
                    if (it.next() <= inicio + 1e-9) it.remove();
                if (activos.size() < puntos.get(x.idLector()).capacidad()) break;
                inicio = activos.stream().mapToDouble(Double::doubleValue).min().orElse(inicio);
            }
            double duracion = x.duracionSegundos() / 60.0, fin = inicio + duracion;
            activos.add(fin);
            maxFin = Math.max(maxFin, fin);
            maxCola = Math.max(maxCola, Math.max(0, inicio - x.inicioRelativoMinutos()));
            uso.merge(x.idLector(), duracion, Double::sum);
            sumaDuracion += x.duracionSegundos();
            Map<String, Object> fila = new LinkedHashMap<>();
            fila.put("id", x.recorridoId());
            fila.put("recorridoId", x.recorridoId());
            fila.put("ramal", x.ramal());
            fila.put("sentido", x.sentido());
            fila.put("uidTag", x.uidTag());
            fila.put("idLector", x.idLector());
            fila.put("llegadaObservada", x.inicioRelativoMinutos());
            fila.put("inicioCalculado", inicio);
            fila.put("finCalculado", fin);
            fila.put("duracionMinutos", duracion);
            fila.put("duracionSegundos", x.duracionSegundos());
            fila.put("esperaExterior", inicio - x.inicioRelativoMinutos());
            fila.put("completo", true);
            filas.add(fila);
            Map<String, Object> limite = new LinkedHashMap<>();
            limite.put("recorridoId", x.recorridoId());
            limite.put("inicio", inicio);
            limite.put("fin", fin);
            limites.add(limite);
        }
        int muestras = filas.size();
        Map<String, Object> resumen = new LinkedHashMap<>();
        resumen.put("tipoEscenario", "OBSERVACION_MANUAL_EXTERIOR");
        resumen.put("llegadas", muestras);
        resumen.put("despachos", muestras);
        resumen.put("abiertos", 0);
        resumen.put("maxColaTotal", (int) Math.ceil(maxCola > 0 ? 1 : 0));
        resumen.put("intercambiosExteriores", muestras);
        resumen.put(
                "intercambioExteriorMediaSegundos", muestras == 0 ? null : sumaDuracion / muestras);
        resumen.put(
                "esperaMediaExteriorMinutos",
                muestras == 0
                        ? null
                        : filas.stream()
                                .mapToDouble(f -> ((Number) f.get("esperaExterior")).doubleValue())
                                .average()
                                .orElse(0));
        resumen.put(
                "duracionMediaExteriorSegundos", muestras == 0 ? null : sumaDuracion / muestras);
        resumen.put("capacidadAplicada", true);
        resumen.put("salidasObservadasImpuestas", false);
        List<Map<String, Object>> ocupacion = new ArrayList<>();
        for (var p : c.puntos())
            if (uso.containsKey(p.lector())) {
                double minutosUnidad = uso.get(p.lector());
                ocupacion.add(
                        Map.of(
                                "posicion",
                                p.codigo(),
                                "minutosUnidad",
                                minutosUnidad,
                                "utilizacion",
                                minutosUnidad / (c.horizonte() * p.capacidad())));
            }
        Map<String, Object> evidencia = new LinkedHashMap<>();
        evidencia.put(
                "transiciones",
                List.of("LLEGADA_EXTERIOR", "INTERCAMBIO_EXTERIOR", "LIBERACION_EXTERIOR"));
        evidencia.put("intervalosRecalculados", true);
        evidencia.put("salidasObservadasImpuestas", false);
        evidencia.put("limites", limites);
        resumen.put("evidencia", evidencia);
        Paso paso = new Paso(0, Map.of(), Map.of(), List.of());
        return new Resultado(1, c, List.of(paso), resumen, filas, ocupacion);
    }

    private void acumular(
            OperacionSesion motor,
            Map<String, Medida> medidas,
            Map<String, Double> usos,
            double delta) {
        if (delta < 0) throw new IllegalStateException("Reloj experimental regresivo");
        motor.detalles()
                .forEach(
                        (id, d) -> {
                            var m = medidas.get(id);
                            if (m == null) return;
                            if (d.estado().equals("EN_ESPERA_ANDEN")) m.espera += delta;
                            if (d.estado().equals("DESCANSANDO")) m.descanso += delta;
                            if (usos.containsKey(d.ubicacion())) {
                                m.posicion += delta;
                                usos.merge(d.ubicacion(), delta, Double::sum);
                            }
                        });
    }
}
