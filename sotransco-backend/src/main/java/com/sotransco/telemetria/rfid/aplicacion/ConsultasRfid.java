package com.sotransco.telemetria.rfid.aplicacion;

import com.sotransco.telemetria.config.DashboardProperties;
import com.sotransco.telemetria.infraestructura.sqlite.EsquemaBackend;
import com.sotransco.telemetria.infraestructura.sqlite.SqlBackend;
import com.sotransco.telemetria.monitoreo.sqlite.PanelTelemetriaDAO;
import com.sotransco.telemetria.operacion.dominio.Ramal;
import com.sotransco.telemetria.web.FalloApi;

import org.springframework.stereotype.Service;

import java.time.*;
import java.util.*;

@Service
public class ConsultasRfid {
    private final double ventana;

    public ConsultasRfid(EsquemaBackend esquema, DashboardProperties propiedades) {
        this.ventana = propiedades.getVentanaMinutos();
        if (!Double.isFinite(ventana) || ventana <= 0 || ventana > 43200)
            throw new IllegalArgumentException("Ventana de panel inválida");
    }

    public List<Map<String, Object>> lecturas(String entorno, String canal) {
        return SqlBackend.tx(
                con ->
                        SqlBackend.filas(
                                con,
                                "SELECT * FROM tbl_rfid_recibidas WHERE entorno=? AND canal=? ORDER"
                                        + " BY orden DESC LIMIT 100",
                                entorno,
                                canal));
    }

    public Map<String, Object> pagina(String entorno, String canal, long antes, int limite) {
        if (antes <= 0 || limite < 1 || limite > 100)
            throw FalloApi.invalido("Cursor positivo y límite entre 1 y 100 requeridos");
        return SqlBackend.tx(
                con -> {
                    var filas =
                            SqlBackend.filas(
                                    con,
                                    "SELECT * FROM tbl_rfid_recibidas WHERE entorno=? AND canal=?"
                                            + " AND orden<? ORDER BY orden DESC LIMIT ?",
                                    entorno,
                                    canal,
                                    antes,
                                    limite + 1);
                    boolean mas = filas.size() > limite;
                    var items = List.copyOf(filas.subList(0, Math.min(limite, filas.size())));
                    return Map.of(
                            "items",
                            items,
                            "hayMas",
                            mas,
                            "antes",
                            items.isEmpty() ? antes : SqlBackend.numero(items.getLast(), "orden"));
                });
    }

    public PanelTelemetriaDAO.Panel panel(String entorno, String canal) {
        return SqlBackend.tx(
                con -> {
                    List<PanelTelemetriaDAO.Bahia> bahias = new ArrayList<>();
                    Map<String, List<PanelTelemetriaDAO.Bus>> ocupacion = new HashMap<>();
                    for (var bus :
                            SqlBackend.filas(
                                    con,
                                    """
SELECT e.anden_id_interno,a.id,a.placa,a.ramal FROM tbl_estado_observado e
JOIN tbl_autobuses a ON a.id_interno=e.bus_id_interno
WHERE e.entorno=? AND e.canal=? AND e.anden_id_interno IS NOT NULL ORDER BY a.id
""",
                                    entorno,
                                    canal)) {
                        ocupacion
                                .computeIfAbsent(
                                        bus.get("anden_id_interno").toString(),
                                        k -> new ArrayList<>())
                                .add(
                                        new PanelTelemetriaDAO.Bus(
                                                bus.get("id").toString(),
                                                bus.get("placa").toString(),
                                                bus.get("ramal").toString()));
                    }
                    Map<String, Long> ultimas = new HashMap<>();
                    for (var f :
                            SqlBackend.filas(
                                    con,
                                    """
SELECT anden_id_interno,MAX(instante_ms) instante FROM tbl_rfid_recibidas
WHERE entorno=? AND canal=? AND aplicada=1 AND anden_id_interno IS NOT NULL GROUP BY anden_id_interno
""",
                                    entorno,
                                    canal))
                        ultimas.put(
                                f.get("anden_id_interno").toString(),
                                SqlBackend.numero(f, "instante"));
                    for (var a :
                            SqlBackend.filas(
                                    con, "SELECT * FROM tbl_mapeo_andenes ORDER BY id_lector")) {
                        var buses =
                                ocupacion.getOrDefault(a.get("id_interno").toString(), List.of());
                        Long instante = ultimas.get(a.get("id_interno").toString());
                        bahias.add(
                                new PanelTelemetriaDAO.Bahia(
                                        a.get("id_anden").toString(),
                                        buses.size(),
                                        instante != null,
                                        List.copyOf(buses),
                                        ((Number) a.get("id_lector")).intValue(),
                                        String.valueOf(a.get("grupo")),
                                        ((Number) a.get("capacidad")).intValue(),
                                        instante,
                                        Long.getLong("telemetria.rfid.vigenciaMs", 90000L)));
                    }
                    List<PanelTelemetriaDAO.Lectura> lecturas = new ArrayList<>();
                    for (var f :
                            SqlBackend.filas(
                                    con,
                                    "SELECT * FROM tbl_rfid_recibidas WHERE entorno=? AND canal=?"
                                            + " ORDER BY orden DESC LIMIT 20",
                                    entorno,
                                    canal))
                        lecturas.add(
                                new PanelTelemetriaDAO.Lectura(
                                        SqlBackend.numero(f, "orden"),
                                        Instant.ofEpochMilli(SqlBackend.numero(f, "instante_ms"))
                                                .toString(),
                                        f.get("uid_tag").toString(),
                                        ((Number) f.get("id_lector")).intValue(),
                                        f.get("tipo").toString(),
                                        0));
                    long hasta = System.currentTimeMillis(),
                            desde = hasta - (long) (ventana * 60000);
                    var tasas =
                            SqlBackend.fila(
                                    con,
                                    """
SELECT SUM(CASE WHEN tipo='LLEGADA_SISTEMA' THEN 1 ELSE 0 END) llegadas,
SUM(CASE WHEN tipo='SALIDA_SISTEMA' THEN 1 ELSE 0 END) salidas FROM tbl_rfid_recibidas
WHERE entorno=? AND canal=? AND aplicada=1 AND instante_ms BETWEEN ? AND ?
""",
                                    entorno,
                                    canal,
                                    desde,
                                    hasta);
                    double lambda =
                            tasas.get("llegadas") == null
                                    ? 0
                                    : ((Number) tasas.get("llegadas")).doubleValue() / ventana;
                    double salidas =
                            tasas.get("salidas") == null
                                    ? 0
                                    : ((Number) tasas.get("salidas")).doubleValue() / ventana;
                    List<Map<String, Object>> rutas = resumenRutas(con, entorno, canal);
                    List<Map<String, Object>> metricasBahias = metricasBahias(con, entorno, canal);
                    Map<String, Object> intercambioExterior =
                            resumenIntercambioExterior(con, entorno, canal);
                    return new PanelTelemetriaDAO.Panel(
                            0,
                            lambda,
                            salidas,
                            List.copyOf(bahias),
                            List.copyOf(lecturas),
                            "OBSERVACION",
                            entorno.equals("REAL") ? null : canal,
                            rutas,
                            metricasBahias,
                            intercambioExterior);
                });
    }

    private Map<String, Object> resumenIntercambioExterior(
            java.sql.Connection con, String entorno, String canal) throws java.sql.SQLException {
        Map<String, Long> inicios = new HashMap<>();
        long muestras = 0;
        double totalSegundos = 0;
        try (var ps =
                con.prepareStatement(
                        """
                        SELECT bus_id_interno,recorrido_id,anden_id_interno,tipo,instante_ms
                        FROM tbl_rfid_recibidas
                        WHERE entorno=? AND canal=? AND aplicada=1
                          AND tipo IN ('INICIO_INTERCAMBIO_EXTERIOR','FIN_INTERCAMBIO_EXTERIOR')
                        ORDER BY instante_ms,orden
                        """)) {
            ps.setString(1, entorno);
            ps.setString(2, canal);
            try (var rs = ps.executeQuery()) {
                while (rs.next()) {
                    String clave =
                            rs.getString("bus_id_interno")
                                    + "|"
                                    + rs.getString("recorrido_id")
                                    + "|"
                                    + rs.getString("anden_id_interno");
                    if ("INICIO_INTERCAMBIO_EXTERIOR".equals(rs.getString("tipo"))) {
                        inicios.put(clave, rs.getLong("instante_ms"));
                    } else {
                        Long inicio = inicios.remove(clave);
                        if (inicio != null && rs.getLong("instante_ms") > inicio) {
                            muestras++;
                            totalSegundos += (rs.getLong("instante_ms") - inicio) / 1000.0;
                        }
                    }
                }
            }
        }
        Map<String, Object> resumen = new LinkedHashMap<>();
        resumen.put("muestras", muestras);
        resumen.put("mediaSegundos", muestras == 0 ? null : totalSegundos / muestras);
        return resumen;
    }

    private List<Map<String, Object>> resumenRutas(
            java.sql.Connection con, String entorno, String canal) throws java.sql.SQLException {
        Map<String, Map<String, Object>> porRuta = new LinkedHashMap<>();
        for (var ramal : Ramal.values()) {
            Map<String, Object> fila = new LinkedHashMap<>();
            fila.put("ruta", ramal.getCodigo().replace("-", ""));
            fila.put("codigo", ramal.name());
            fila.put("destino", ramal.getDestino());
            fila.put("estado", "SIN_UNIDAD");
            fila.put("unidades", new ArrayList<Map<String, Object>>());
            porRuta.put(ramal.name(), fila);
        }
        for (var f :
                SqlBackend.filas(
                        con,
                        """
SELECT e.bus_id_interno,e.anden_id_interno,e.estado,e.ultimo_ms,e.recorrido_id,
       a.id,a.placa,a.ramal,a.nombre_visible,m.id_anden,
       (SELECT punto.grupo FROM tbl_rfid_recibidas lectura
        JOIN tbl_mapeo_andenes punto ON punto.id_interno=lectura.anden_id_interno
        WHERE lectura.entorno=e.entorno AND lectura.canal=e.canal
          AND lectura.bus_id_interno=e.bus_id_interno AND lectura.aplicada=1
        ORDER BY lectura.instante_ms DESC,lectura.orden DESC LIMIT 1) sentido
FROM tbl_estado_observado e
JOIN tbl_autobuses a ON a.id_interno=e.bus_id_interno
LEFT JOIN tbl_mapeo_andenes m ON m.id_interno=e.anden_id_interno
WHERE e.entorno=? AND e.canal=? AND a.activo=1
ORDER BY e.ultimo_ms DESC
""",
                        entorno,
                        canal)) {
            String ramal = String.valueOf(f.get("ramal"));
            Map<String, Object> fila = porRuta.get(ramal);
            if (fila == null) continue;
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> unidades = (List<Map<String, Object>>) fila.get("unidades");
            Map<String, Object> unidad = new LinkedHashMap<>();
            unidad.put("id", f.get("id"));
            unidad.put("nombre", f.get("nombre_visible"));
            unidad.put("placa", f.get("placa"));
            unidad.put("estado", estadoLegible(String.valueOf(f.get("estado"))));
            unidad.put("estadoCodigo", f.get("estado"));
            unidad.put("bahia", f.get("id_anden"));
            unidad.put("recorridoId", f.get("recorrido_id"));
            unidad.put("ultimaLectura", f.get("ultimo_ms"));
            unidad.put("sentido", f.get("sentido"));
            unidades.add(unidad);
        }
        porRuta.values()
                .forEach(
                        fila -> {
                            @SuppressWarnings("unchecked")
                            List<Map<String, Object>> unidades =
                                    (List<Map<String, Object>>) fila.get("unidades");
                            if (!unidades.isEmpty()) {
                                boolean algunaDentro =
                                        unidades.stream()
                                                .anyMatch(
                                                        u ->
                                                                !"FUERA"
                                                                        .equals(
                                                                                u.get(
                                                                                        "estadoCodigo")));
                                fila.put("estado", algunaDentro ? "ACTIVA" : "FUERA");
                            }
                        });
        return new ArrayList<>(porRuta.values());
    }

    private String estadoLegible(String estado) {
        return switch (estado) {
            case "EN_TERMINAL" -> "En terminal";
            case "EN_POSICION" -> "En bahía";
            case "EN_ESPERA_ANDEN" -> "En espera";
            case "DESCANSANDO" -> "En descanso";
            case "FUERA" -> "Fuera de terminal";
            default -> estado.replace('_', ' ');
        };
    }

    private List<Map<String, Object>> metricasBahias(
            java.sql.Connection con, String entorno, String canal) throws java.sql.SQLException {
        Map<String, List<Double>> duraciones = new LinkedHashMap<>();
        Map<String, Long> entrada = new HashMap<>();
        for (var f :
                SqlBackend.filas(
                        con,
                        """
SELECT r.bus_id_interno,r.recorrido_id,r.anden_id_interno,r.codigo_anden_snapshot,
       r.tipo,r.instante_ms
FROM tbl_rfid_recibidas r
WHERE r.entorno=? AND r.canal=? AND r.aplicada=1
  AND r.tipo IN ('ENTRADA_POSICION','SALIDA_POSICION')
ORDER BY r.instante_ms,r.orden
""",
                        entorno,
                        canal)) {
            String clave =
                    String.valueOf(f.get("bus_id_interno"))
                            + "|"
                            + f.get("recorrido_id")
                            + "|"
                            + f.get("anden_id_interno");
            String tipo = String.valueOf(f.get("tipo"));
            long instante = SqlBackend.numero(f, "instante_ms");
            if ("ENTRADA_POSICION".equals(tipo)) entrada.put(clave, instante);
            else if (entrada.containsKey(clave)) {
                double minutos = (instante - entrada.remove(clave)) / 60000.0;
                if (minutos > 0)
                    duraciones
                            .computeIfAbsent(
                                    String.valueOf(f.get("codigo_anden_snapshot")),
                                    k -> new ArrayList<>())
                            .add(minutos);
            }
        }
        List<Map<String, Object>> resultado = new ArrayList<>();
        for (var a :
                SqlBackend.filas(
                        con, "SELECT id_anden FROM tbl_mapeo_andenes ORDER BY id_lector")) {
            String codigo = String.valueOf(a.get("id_anden"));
            List<Double> muestras = duraciones.getOrDefault(codigo, List.of());
            double promedio =
                    muestras.stream().mapToDouble(Double::doubleValue).average().orElse(0);
            Map<String, Object> fila = new LinkedHashMap<>();
            fila.put("bahia", codigo);
            fila.put("promedioMinutos", promedio);
            fila.put("visitasCompletas", muestras.size());
            fila.put("estado", muestras.isEmpty() ? "Sin muestras" : "Calculado");
            resultado.add(fila);
        }
        return resultado;
    }
}
