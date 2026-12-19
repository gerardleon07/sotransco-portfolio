package com.sotransco.telemetria.metricas.aplicacion;

import com.sotransco.telemetria.infraestructura.sqlite.EsquemaBackend;
import com.sotransco.telemetria.infraestructura.sqlite.SqlBackend;
import com.sotransco.telemetria.monitoreo.sqlite.PanelTelemetriaDAO;
import com.sotransco.telemetria.web.FalloApi;

import org.springframework.stereotype.Service;

import java.sql.*;
import java.time.Instant;
import java.util.*;

/** Métricas descriptivas: no diagnostica estabilidad de colas con muestras parciales. */
@Service
public class MetricasBackend {
    public MetricasBackend(EsquemaBackend esquema, PanelTelemetriaDAO panel) {}

    private static final class Media {
        long n;
        double promedio, m2;

        void agregar(double x) {
            n++;
            double d = x - promedio;
            promedio += d / n;
            m2 += d * (x - promedio);
        }

        Map<String, Object> resumen() {
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("muestras", n);
            r.put("mediaMinutos", n == 0 ? null : promedio);
            r.put("varianzaMuestral", n < 2 ? null : Math.max(0, m2 / (n - 1)));
            r.put("desviacionEstandar", n < 2 ? null : Math.sqrt(Math.max(0, m2 / (n - 1))));
            return r;
        }
    }

    private static final class Resumen {
        long llegadas, salidas, incompletos, cero;
        final Media servicio = new Media(),
                espera = new Media(),
                descanso = new Media(),
                permanencia = new Media();
        final Media intercambioExterior = new Media();
        final Map<String, Media> fases = new LinkedHashMap<>();
    }

    private static final class Ciclo {
        String ramal, recorrido, posicion;
        double llegada, inicioPos;
        Double esperaDesde, descansoDesde;
        double esperaTotal, descansoTotal;
        boolean esperaConocida, descansoConocido, simulada;
        String faseActual;
        double inicioFase;
        final Map<String, Double> fases = new HashMap<>();
    }

    private static final class Calculo {
        final double desde, hasta;
        final Map<String, Ciclo> ciclos = new HashMap<>();
        final Map<String, Double> intercambiosExteriores = new HashMap<>();
        final Map<String, Resumen> porRamal = new TreeMap<>();

        Calculo(double desde, double hasta) {
            this.desde = desde;
            this.hasta = hasta;
        }

        boolean dentro(double t) {
            return t >= desde && t < hasta;
        }

        Resumen resumen(String ramal) {
            return porRamal.computeIfAbsent(ramal, k -> new Resumen());
        }

        void llegada(String bus, String ramal, String recorrido, double t, boolean sim) {
            Resumen r = resumen(ramal);
            if (dentro(t)) r.llegadas++;
            Ciclo anterior = ciclos.get(bus);
            if (anterior != null && dentro(t)) r.incompletos++;
            Ciclo c = new Ciclo();
            c.ramal = ramal;
            c.recorrido = recorrido;
            c.llegada = t;
            c.esperaConocida = sim;
            c.descansoConocido = sim;
            c.simulada = sim;
            ciclos.put(bus, c);
        }

        void cerrarVisita(Ciclo c, double t) {
            if (c.posicion == null) return;
            Resumen r = resumen(c.ramal);
            if (dentro(t)) {
                double duracion = t - c.inicioPos;
                if (duracion > 0) r.servicio.agregar(duracion);
                else r.cero++;
            }
            c.posicion = null;
        }

        void asignar(Ciclo c, String posicion, double t) {
            if (posicion == null) return;
            if (c.posicion != null) {
                // Sin salida observada no se inventa el fin de la visita anterior.
                if (dentro(t)) resumen(c.ramal).incompletos++;
            }
            c.posicion = posicion;
            c.inicioPos = t;
        }

        void estado(Ciclo c, String estado, double t) {
            if (c.simulada) {
                String fase =
                        switch (estado == null ? "" : estado) {
                            case "DESEMBARCANDO" -> "DESEMBARQUE";
                            case "ABORDANDO" -> "ABORDAJE";
                            case "ABORDANDO_Y_DESEMBARCANDO" -> "INTERCAMBIO";
                            default -> null;
                        };
                if (!Objects.equals(fase, c.faseActual)) {
                    if (c.faseActual != null && t > c.inicioFase && dentro(t))
                        resumen(c.ramal)
                                .fases
                                .computeIfAbsent(c.faseActual, k -> new Media())
                                .agregar(t - c.inicioFase);
                    c.faseActual = fase;
                    c.inicioFase = t;
                }
            }
            if ("EN_ESPERA_ANDEN".equals(estado)) {
                c.esperaConocida = true;
                if (c.esperaDesde == null) c.esperaDesde = t;
            } else if (c.esperaDesde != null) {
                c.esperaTotal += Math.max(0, t - c.esperaDesde);
                c.esperaDesde = null;
            }
            if ("DESCANSANDO".equals(estado)) {
                c.descansoConocido = true;
                if (c.descansoDesde == null) c.descansoDesde = t;
            } else if (c.descansoDesde != null) {
                c.descansoTotal += Math.max(0, t - c.descansoDesde);
                c.descansoDesde = null;
            }
        }

        void salir(String bus, Ciclo c, double t, boolean sim) {
            if (sim) cerrarVisita(c, t);
            else if (c.posicion != null && dentro(t)) resumen(c.ramal).incompletos++;
            estado(c, "FUERA", t);
            if (dentro(t)) {
                Resumen r = resumen(c.ramal);
                r.salidas++;
                r.permanencia.agregar(Math.max(0, t - c.llegada));
                if (c.esperaConocida) r.espera.agregar(c.esperaTotal);
                if (c.descansoConocido) r.descanso.agregar(c.descansoTotal);
                r.incompletos += c.fases.size();
            }
            ciclos.remove(bus);
        }

        void iniciarIntercambioExterior(
                String bus, String ramal, String recorrido, String posicion, double t) {
            intercambiosExteriores.put(bus + "|" + recorrido + "|" + posicion, t);
            resumen(ramal);
        }

        void finalizarIntercambioExterior(
                String bus, String ramal, String recorrido, String posicion, double t) {
            Double inicio = intercambiosExteriores.remove(bus + "|" + recorrido + "|" + posicion);
            if (inicio == null) {
                if (dentro(t)) resumen(ramal).incompletos++;
                return;
            }
            double duracion = t - inicio;
            if (dentro(t)) {
                if (duracion > 0) resumen(ramal).intercambioExterior.agregar(duracion);
                else resumen(ramal).cero++;
            }
        }

        Map<String, Object> resultado(String origen, String canal) {
            List<Map<String, Object>> filas = new ArrayList<>();
            porRamal.forEach(
                    (ramal, r) -> {
                        Map<String, Object> f = new LinkedHashMap<>();
                        f.put("ramal", ramal);
                        f.put("llegadas", r.llegadas);
                        f.put("despachos", r.salidas);
                        f.put("lambda", r.llegadas / (hasta - desde));
                        f.put("tasaSalidas", r.salidas / (hasta - desde));
                        f.put("servicioEnPosicion", r.servicio.resumen());
                        f.put("muServicio", r.servicio.n == 0 ? null : 1.0 / r.servicio.promedio);
                        f.put("esperaEnColaPorRecorrido", r.espera.resumen());
                        f.put("descansoPorRecorrido", r.descanso.resumen());
                        f.put("permanenciaSistema", r.permanencia.resumen());
                        Map<String, Object> exterior = r.intercambioExterior.resumen();
                        exterior.put(
                                "mediaSegundos",
                                r.intercambioExterior.n == 0
                                        ? null
                                        : r.intercambioExterior.promedio * 60.0);
                        f.put("intercambioExterior", exterior);
                        Map<String, Object> fases = new LinkedHashMap<>();
                        r.fases.forEach((nombre, m) -> fases.put(nombre, m.resumen()));
                        f.put("fasesDePasajeros", fases);
                        f.put("intervalosIncompletos", r.incompletos);
                        f.put("duracionesNoPositivasExcluidas", r.cero);
                        f.put("rho", null);
                        filas.add(f);
                    });
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("versionContrato", 1);
            r.put("origen", origen);
            r.put("canal", canal);
            r.put("desdeMinuto", desde);
            r.put("hastaMinuto", hasta);
            r.put("duracionMinutos", hasta - desde);
            r.put("porRamal", filas);
            r.put("recorridosAbiertos", ciclos.size());
            r.put(
                    "visitasAbiertas",
                    ciclos.values().stream().filter(c -> c.posicion != null).count());
            r.put(
                    "fasesAbiertas",
                    ciclos.values().stream()
                            .mapToInt(c -> c.fases.size() + (c.faseActual == null ? 0 : 1))
                            .sum());
            r.put(
                    "metodologia",
                    Map.of(
                            "ventana",
                            "[desde,hasta); muestras por instante de cierre",
                            "muServicio",
                            "1/media de visitas completas a una posición; incluye toda la"
                                    + " permanencia en esa posición",
                            "tasaSalidas",
                            "despachos del sistema/minuto; no equivale a muServicio",
                            "espera",
                            "solo intervalos explícitos de cola; no se deduce de una detección"
                                    + " RFID",
                            "rho",
                            "No se estima por ramal: los puestos pueden ser compartidos y las"
                                    + " muestras no prueban estabilidad"));
            return r;
        }
    }

    private void ventana(double desde, double hasta) {
        if (!Double.isFinite(desde) || !Double.isFinite(hasta) || desde < 0 || hasta <= desde)
            throw FalloApi.invalido("Ventana positiva requerida");
    }

    public Map<String, Object> simulacion(String sesion, double desde, double hasta) {
        ventana(desde, hasta);
        if (sesion == null || sesion.isBlank()) throw FalloApi.invalido("sesionId requerido");
        return SqlBackend.tx(
                con -> {
                    Calculo c = new Calculo(desde, hasta);
                    try (var ps =
                            con.prepareStatement(
                                    """
SELECT * FROM tbl_simulacion_lecturas WHERE sesion_id=? AND version_contrato=1 AND tiempo_simulacion<?
ORDER BY tiempo_simulacion,id_registro
""")) {
                        ps.setString(1, sesion);
                        ps.setDouble(2, hasta);
                        try (var rs = ps.executeQuery()) {
                            while (rs.next()) {
                                String bus = rs.getString("bus_id_interno"),
                                        ramal = rs.getString("ramal_snapshot"),
                                        evento = rs.getString("evento_logico");
                                if (bus == null || ramal == null) continue;
                                double t = rs.getDouble("tiempo_simulacion");
                                if (evento.equals("LLEGADA_BUS"))
                                    c.llegada(bus, ramal, null, t, true);
                                Ciclo ciclo = c.ciclos.get(bus);
                                if (ciclo == null) continue;
                                c.estado(ciclo, rs.getString("estado_simulado"), t);
                                if (evento.equals("ASIGNACION_ANDEN"))
                                    c.asignar(ciclo, rs.getString("anden_id_interno"), t);
                                if (evento.equals("LIBERACION_ANDEN")) c.cerrarVisita(ciclo, t);
                                if (evento.equals("DESPACHO")) c.salir(bus, ciclo, t, true);
                            }
                        }
                    }
                    return c.resultado("SIMULACION", sesion);
                });
    }

    public Map<String, Object> observado(
            String entorno, String canal, String desdeTexto, String hastaTexto) {
        long desdeMs, hastaMs;
        try {
            desdeMs = Instant.parse(desdeTexto).toEpochMilli();
            hastaMs = Instant.parse(hastaTexto).toEpochMilli();
        } catch (Exception ex) {
            throw FalloApi.invalido("desde/hasta deben ser fechas ISO-8601 con zona");
        }
        if (hastaMs <= desdeMs || desdeMs < 0 || hastaMs - desdeMs > 31L * 86400000)
            throw FalloApi.invalido("Ventana observada máxima de 31 días");
        if (canal == null || canal.isBlank()) throw FalloApi.invalido("Canal requerido");
        final long fin = hastaMs;
        Calculo c = new Calculo(desdeMs / 60000.0, hastaMs / 60000.0);
        return SqlBackend.tx(
                con -> {
                    try (var ps =
                            con.prepareStatement(
                                    """
SELECT * FROM tbl_rfid_recibidas WHERE entorno=? AND canal=? AND aplicada=1 AND instante_ms<?
ORDER BY instante_ms,orden
""")) {
                        ps.setString(1, entorno);
                        ps.setString(2, canal);
                        ps.setLong(3, fin);
                        try (var rs = ps.executeQuery()) {
                            while (rs.next()) {
                                String bus = rs.getString("bus_id_interno"),
                                        ramal = rs.getString("ramal_snapshot"),
                                        evento = rs.getString("tipo"),
                                        recorrido = rs.getString("recorrido_id");
                                if (bus == null || ramal == null) continue;
                                double t = rs.getLong("instante_ms") / 60000.0;
                                if (evento.equals("LLEGADA_SISTEMA"))
                                    c.llegada(bus, ramal, recorrido, t, false);
                                if (evento.equals("INICIO_INTERCAMBIO_EXTERIOR")) {
                                    c.iniciarIntercambioExterior(
                                            bus,
                                            ramal,
                                            recorrido,
                                            rs.getString("anden_id_interno"),
                                            t);
                                    continue;
                                }
                                if (evento.equals("FIN_INTERCAMBIO_EXTERIOR")) {
                                    c.finalizarIntercambioExterior(
                                            bus,
                                            ramal,
                                            recorrido,
                                            rs.getString("anden_id_interno"),
                                            t);
                                    continue;
                                }
                                Ciclo ciclo = c.ciclos.get(bus);
                                if (ciclo == null || !Objects.equals(ciclo.recorrido, recorrido))
                                    continue;
                                String posicion = rs.getString("anden_id_interno");
                                if (evento.equals("ENTRADA_POSICION")) {
                                    c.asignar(ciclo, posicion, t);
                                    c.estado(ciclo, "EN_POSICION", t);
                                }
                                if (evento.equals("SALIDA_POSICION")) c.cerrarVisita(ciclo, t);
                                if (evento.equals("INICIO_ESPERA")) {
                                    ciclo.esperaConocida = true;
                                    c.estado(ciclo, "EN_ESPERA_ANDEN", t);
                                }
                                if (evento.equals("FIN_ESPERA")) c.estado(ciclo, "EN_TERMINAL", t);
                                if (evento.equals("INICIO_DESCANSO")) {
                                    ciclo.descansoConocido = true;
                                    c.estado(ciclo, "DESCANSANDO", t);
                                }
                                if (evento.equals("FIN_DESCANSO"))
                                    c.estado(ciclo, "EN_TERMINAL", t);
                                if (evento.equals("INICIO_SERVICIO")) {
                                    Double anterior =
                                            ciclo.fases.put(
                                                    posicion + ":" + rs.getString("fase"), t);
                                    if (anterior != null && c.dentro(t))
                                        c.resumen(ramal).incompletos++;
                                }
                                if (evento.equals("FIN_SERVICIO")) {
                                    String fase = rs.getString("fase");
                                    Double inicio = ciclo.fases.remove(posicion + ":" + fase);
                                    if (inicio != null && t > inicio && c.dentro(t))
                                        c.resumen(ramal)
                                                .fases
                                                .computeIfAbsent(fase, k -> new Media())
                                                .agregar(t - inicio);
                                }
                                if (evento.equals("SALIDA_SISTEMA")) c.salir(bus, ciclo, t, false);
                            }
                        }
                    }
                    Map<String, Object> resultado = c.resultado(entorno, canal);
                    resultado.remove("desdeMinuto");
                    resultado.remove("hastaMinuto");
                    resultado.put("desde", desdeTexto);
                    resultado.put("hasta", hastaTexto);
                    return resultado;
                });
    }
}
