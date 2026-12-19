package com.sotransco.telemetria.rfid.aplicacion;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sotransco.telemetria.acceso.aplicacion.SesionesAcceso;
import com.sotransco.telemetria.config.DashboardProperties;
import com.sotransco.telemetria.despacho.aplicacion.DespachoBackend;
import com.sotransco.telemetria.infraestructura.sqlite.EsquemaBackend;
import com.sotransco.telemetria.infraestructura.sqlite.SqlBackend;
import com.sotransco.telemetria.operacion.dominio.Ramal;
import com.sotransco.telemetria.monitoreo.sqlite.PanelTelemetriaDAO;
import com.sotransco.telemetria.web.FalloApi;

import org.springframework.stereotype.Service;

import java.time.*;
import java.util.*;

@Service
public class RfidBackend {
    public record Lectura(
            String mensajeId,
            String dispositivoId,
            String canal,
            String uidTag,
            Integer idLector,
            String instante,
            String tipo,
            String recorridoId,
            String fase) {}

    private static final Set<String> TIPOS =
            Set.of(
                    "DETECCION",
                    "LLEGADA_SISTEMA",
                    "ENTRADA_POSICION",
                    "SALIDA_POSICION",
                    "INICIO_SERVICIO",
                    "FIN_SERVICIO",
                    "SALIDA_SISTEMA",
                    "INICIO_ESPERA",
                    "FIN_ESPERA",
                    "INICIO_DESCANSO",
                    "FIN_DESCANSO",
                    "INICIO_INTERCAMBIO_EXTERIOR",
                    "FIN_INTERCAMBIO_EXTERIOR");
    private static final Set<String> FASES = Set.of("DESEMBARQUE", "ABORDAJE", "INTERCAMBIO");
    private final ObjectMapper json;
    private final double ventana;

    public RfidBackend(EsquemaBackend esquema, ObjectMapper json, DashboardProperties propiedades) {
        this.json = json;
        this.ventana = propiedades.getVentanaMinutos();
        if (!Double.isFinite(ventana) || ventana <= 0 || ventana > 43200)
            throw new IllegalArgumentException("Ventana de panel inválida");
    }

    private String texto(String s, String campo, int limite) {
        if (s == null || s.isBlank() || s.length() > limite)
            throw FalloApi.invalido(campo + " requerido; máximo " + limite + " caracteres");
        return s.trim();
    }

    public Map<String, Object> recibir(String entorno, Lectura p) {
        String mensaje = texto(p.mensajeId(), "mensajeId", 100),
                dispositivo = texto(p.dispositivoId(), "dispositivoId", 100);
        String uid = texto(p.uidTag(), "uidTag", 128), tipo = texto(p.tipo(), "tipo", 40);
        String canal = entorno.equals("REAL") ? "REAL" : texto(p.canal(), "canal", 100);
        if (!TIPOS.contains(tipo)) throw FalloApi.invalido("Tipo de observación no reconocido");
        if (p.idLector() == null || p.idLector() < 1 || p.idLector() > 65535)
            throw FalloApi.invalido("Lector inválido");
        String recorrido =
                tipo.equals("DETECCION")
                        ? p.recorridoId()
                        : texto(p.recorridoId(), "recorridoId", 100);
        if (recorrido != null && recorrido.length() > 100)
            throw FalloApi.invalido("recorridoId demasiado largo");
        boolean servicio = tipo.equals("INICIO_SERVICIO") || tipo.equals("FIN_SERVICIO");
        if (servicio && !FASES.contains(p.fase() == null ? "" : p.fase()))
            throw FalloApi.invalido("fase debe ser DESEMBARQUE, ABORDAJE o INTERCAMBIO");
        if (!servicio && p.fase() != null)
            throw FalloApi.invalido("fase solo se usa en INICIO_SERVICIO/FIN_SERVICIO");
        long instante;
        try {
            instante = Instant.parse(p.instante()).toEpochMilli();
        } catch (Exception ex) {
            throw FalloApi.invalido(
                    "instante debe ser ISO-8601 con zona, por ejemplo 2026-10-28T02:00:00Z");
        }
        if (instante < 0 || instante > System.currentTimeMillis() + 300000)
            throw FalloApi.invalido("Instante inválido o adelantado más de 5 minutos");
        final long observado = instante;
        String huella;
        try {
            huella =
                    SesionesAcceso.hash(
                            json.writeValueAsString(
                                    Arrays.asList(
                                            entorno,
                                            canal,
                                            mensaje,
                                            dispositivo,
                                            uid,
                                            p.idLector(),
                                            observado,
                                            tipo,
                                            recorrido,
                                            p.fase())));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
        final String hash = huella;
        return SqlBackend.escritura(
                con -> {
                    var anterior =
                            SqlBackend.fila(
                                    con,
                                    "SELECT * FROM tbl_rfid_recibidas WHERE entorno=? AND"
                                            + " dispositivo=? AND mensaje_id=?",
                                    entorno,
                                    dispositivo,
                                    mensaje);
                    if (anterior != null) {
                        if (!hash.equals(anterior.get("huella")))
                            throw FalloApi.conflicto("mensajeId reutilizado con otro contenido");
                        return respuesta(anterior, true);
                    }
                    var bus =
                            SqlBackend.fila(
                                    con, "SELECT * FROM tbl_autobuses WHERE uid_tag=?", uid);
                    var punto =
                            SqlBackend.fila(
                                    con,
                                    """
SELECT m.*,l.activo lector_activo FROM tbl_mapeo_andenes m
JOIN tbl_lectores l ON l.id_interno=m.lector_id_interno WHERE l.numero=?
""",
                                    p.idLector());
                    List<String> anomalias = new ArrayList<>();
                    if (bus == null) anomalias.add("UID_NO_REGISTRADO");
                    else if (SqlBackend.numero(bus, "activo") != 1)
                        anomalias.add("AUTOBUS_INACTIVO");
                    if (punto == null) anomalias.add("LECTOR_SIN_POSICION");
                    else if (SqlBackend.numero(punto, "activo") != 1
                            || SqlBackend.numero(punto, "lector_activo") != 1)
                        anomalias.add("PUNTO_INACTIVO");
                    if (bus != null
                            && punto != null
                            && SqlBackend.fila(
                                            con,
                                            "SELECT ramal FROM tbl_anden_ramal WHERE"
                                                    + " anden_id_interno=? AND ramal=?",
                                            punto.get("id_interno"),
                                            bus.get("ramal"))
                                    == null) anomalias.add("RAMAL_NO_PERMITIDO");
                    boolean aplicada = false;
                    if (anomalias.isEmpty() && !tipo.equals("DETECCION")) {
                        String interno = bus.get("id_interno").toString(),
                                posicion = punto.get("id_interno").toString();
                        var estado =
                                SqlBackend.fila(
                                        con,
                                        "SELECT * FROM tbl_estado_observado WHERE entorno=? AND"
                                                + " canal=? AND bus_id_interno=?",
                                        entorno,
                                        canal,
                                        interno);
                        boolean intercambioExterior =
                                Set.of("INICIO_INTERCAMBIO_EXTERIOR", "FIN_INTERCAMBIO_EXTERIOR")
                                                .contains(tipo)
                                        && Set.of("IDA", "REGRESO")
                                                .contains(String.valueOf(punto.get("grupo")));
                        boolean tipoExterior =
                                Set.of("INICIO_INTERCAMBIO_EXTERIOR", "FIN_INTERCAMBIO_EXTERIOR")
                                        .contains(tipo);
                        if (tipoExterior && !intercambioExterior)
                            anomalias.add("TIPO_EXTERIOR_REQUIERE_PUNTO_EXTERIOR");
                        if (estado != null && observado < SqlBackend.numero(estado, "ultimo_ms"))
                            anomalias.add("LECTURA_FUERA_DE_ORDEN");
                        else {
                            boolean nueva = tipo.equals("LLEGADA_SISTEMA");
                            String recorridoAnterior =
                                    estado == null
                                            ? null
                                            : SqlBackend.texto(estado, "recorrido_id");
                            if (intercambioExterior) {
                                boolean inicio = tipo.equals("INICIO_INTERCAMBIO_EXTERIOR");
                                boolean mismoRecorrido =
                                        estado != null
                                                && Objects.equals(recorrido, recorridoAnterior);
                                boolean mismaPosicion =
                                        mismoRecorrido
                                                && Objects.equals(
                                                        posicion, estado.get("anden_id_interno"));
                                boolean abierto =
                                        mismaPosicion
                                                && "INTERCAMBIO_EXTERIOR"
                                                        .equals(estado.get("estado"));
                                if (inicio && abierto)
                                    anomalias.add("INTERCAMBIO_EXTERIOR_YA_INICIADO");
                                if (inicio
                                        && estado != null
                                        && !Set.of("FUERA", "FUERA_EXTERIOR")
                                                .contains(String.valueOf(estado.get("estado"))))
                                    anomalias.add("RECORRIDO_YA_ACTIVO");
                                if (!inicio && !abierto)
                                    anomalias.add("INTERCAMBIO_EXTERIOR_SIN_INICIO");
                                if (anomalias.isEmpty()) {
                                    SqlBackend.actualizar(
                                            con,
                                            """
INSERT INTO tbl_estado_observado(entorno,canal,bus_id_interno,anden_id_interno,ultimo_ms,recorrido_id,estado)
VALUES (?,?,?,?,?,?,?) ON CONFLICT(entorno,canal,bus_id_interno) DO UPDATE SET
anden_id_interno=excluded.anden_id_interno,ultimo_ms=excluded.ultimo_ms,
recorrido_id=excluded.recorrido_id,estado=excluded.estado
""",
                                            entorno,
                                            canal,
                                            interno,
                                            inicio ? posicion : null,
                                            observado,
                                            recorrido,
                                            inicio ? "INTERCAMBIO_EXTERIOR" : "FUERA_EXTERIOR");
                                    aplicada = true;
                                }
                            } else if (!nueva
                                    && (estado == null
                                            || !recorrido.equals(recorridoAnterior)
                                            || "FUERA".equals(estado.get("estado"))))
                                anomalias.add("RECORRIDO_NO_ACTIVO");
                            else if (nueva
                                    && SqlBackend.fila(
                                                    con,
                                                    "SELECT orden FROM tbl_rfid_recibidas WHERE"
                                                        + " entorno=? AND canal=? AND"
                                                        + " bus_id_interno=? AND recorrido_id=? AND"
                                                        + " tipo='LLEGADA_SISTEMA' AND aplicada=1"
                                                        + " LIMIT 1",
                                                    entorno,
                                                    canal,
                                                    interno,
                                                    recorrido)
                                            != null) anomalias.add("RECORRIDO_REUTILIZADO");
                            else if (nueva
                                    && estado != null
                                    && !"FUERA".equals(estado.get("estado")))
                                anomalias.add("RECORRIDO_YA_ACTIVO");
                            else {
                                String actual =
                                        estado == null
                                                ? null
                                                : SqlBackend.texto(estado, "anden_id_interno");
                                String siguiente = actual;
                                String faseEstado =
                                        estado == null
                                                ? "EN_TERMINAL"
                                                : estado.get("estado").toString();
                                if (nueva) {
                                    siguiente = null;
                                    faseEstado = "EN_TERMINAL";
                                }
                                if (tipo.equals("ENTRADA_POSICION")) {
                                    if (posicion.equals(actual))
                                        anomalias.add("ENTRADA_REPETIDA_EN_POSICION");
                                    siguiente = posicion;
                                    faseEstado = "EN_POSICION";
                                }
                                if (tipo.equals("SALIDA_POSICION")) {
                                    if (!posicion.equals(actual))
                                        anomalias.add("SALIDA_NO_COINCIDE_CON_POSICION");
                                    else {
                                        siguiente = null;
                                        faseEstado = "EN_TERMINAL";
                                    }
                                }
                                if (servicio) {
                                    if (!posicion.equals(actual))
                                        anomalias.add("SERVICIO_SIN_ENTRADA_EN_POSICION");
                                    else {
                                        var ingreso =
                                                SqlBackend.fila(
                                                        con,
                                                        """
SELECT COALESCE(MAX(orden),0) ingreso FROM tbl_rfid_recibidas
WHERE entorno=? AND canal=? AND bus_id_interno=? AND recorrido_id=?
AND anden_id_interno=? AND tipo='ENTRADA_POSICION' AND aplicada=1
""",
                                                        entorno,
                                                        canal,
                                                        interno,
                                                        recorrido,
                                                        posicion);
                                        var inicio =
                                                SqlBackend.fila(
                                                        con,
                                                        """
SELECT tipo FROM tbl_rfid_recibidas WHERE entorno=? AND canal=? AND bus_id_interno=?
AND recorrido_id=? AND anden_id_interno=? AND fase=? AND aplicada=1
AND tipo IN ('INICIO_SERVICIO','FIN_SERVICIO') AND orden>? ORDER BY orden DESC LIMIT 1
""",
                                                        entorno,
                                                        canal,
                                                        interno,
                                                        recorrido,
                                                        posicion,
                                                        p.fase(),
                                                        ingreso.get("ingreso"));
                                        boolean abierto =
                                                inicio != null
                                                        && inicio.get("tipo")
                                                                .equals("INICIO_SERVICIO");
                                        if (tipo.equals("INICIO_SERVICIO") && abierto)
                                            anomalias.add("SERVICIO_YA_INICIADO");
                                        if (tipo.equals("FIN_SERVICIO") && !abierto)
                                            anomalias.add("SERVICIO_SIN_INICIO");
                                        faseEstado =
                                                tipo.equals("INICIO_SERVICIO")
                                                        ? p.fase()
                                                        : "EN_POSICION";
                                    }
                                }
                                if (Set.of(
                                                "INICIO_ESPERA",
                                                "FIN_ESPERA",
                                                "INICIO_DESCANSO",
                                                "FIN_DESCANSO")
                                        .contains(tipo)) {
                                    if (actual != null)
                                        anomalias.add("BAHIA_REQUIERE_SALIDA_DE_POSICION");
                                    else if (tipo.equals("INICIO_ESPERA"))
                                        faseEstado = "EN_ESPERA_ANDEN";
                                    else if (tipo.equals("INICIO_DESCANSO"))
                                        faseEstado = "DESCANSANDO";
                                    else if (tipo.equals("FIN_ESPERA")
                                            && !faseEstado.equals("EN_ESPERA_ANDEN"))
                                        anomalias.add("ESPERA_SIN_INICIO");
                                    else if (tipo.equals("FIN_DESCANSO")
                                            && !faseEstado.equals("DESCANSANDO"))
                                        anomalias.add("DESCANSO_SIN_INICIO");
                                    else faseEstado = "EN_TERMINAL";
                                }
                                if (tipo.equals("SALIDA_SISTEMA")) {
                                    siguiente = null;
                                    faseEstado = "FUERA";
                                }
                                if (anomalias.isEmpty()) {
                                    if (siguiente != null) {
                                        var cantidad =
                                                SqlBackend.fila(
                                                        con,
                                                        "SELECT COUNT(*) n FROM"
                                                                + " tbl_estado_observado WHERE"
                                                                + " entorno=? AND canal=? AND"
                                                                + " anden_id_interno=? AND"
                                                                + " bus_id_interno<>?",
                                                        entorno,
                                                        canal,
                                                        siguiente,
                                                        interno);
                                        if (SqlBackend.numero(cantidad, "n")
                                                >= SqlBackend.numero(punto, "capacidad"))
                                            anomalias.add("OCUPACION_SUPERA_CAPACIDAD_OBSERVADA");
                                    }
                                    if (tipo.equals("ENTRADA_POSICION")
                                            && actual != null
                                            && !actual.equals(posicion))
                                        anomalias.add("CAMBIO_POSICION_SIN_SALIDA_PREVIA");
                                    // Una observación no se rechaza por contradecir una
                                    // recomendación o capacidad.
                                    SqlBackend.actualizar(
                                            con,
                                            """
INSERT INTO tbl_estado_observado(entorno,canal,bus_id_interno,anden_id_interno,ultimo_ms,recorrido_id,estado)
VALUES (?,?,?,?,?,?,?) ON CONFLICT(entorno,canal,bus_id_interno) DO UPDATE SET
anden_id_interno=excluded.anden_id_interno,ultimo_ms=excluded.ultimo_ms,
recorrido_id=excluded.recorrido_id,estado=excluded.estado
""",
                                            entorno,
                                            canal,
                                            interno,
                                            siguiente,
                                            observado,
                                            recorrido,
                                            faseEstado);
                                    aplicada = true;
                                }
                            }
                        }
                    }
                    SqlBackend.actualizar(
                            con,
                            """
INSERT INTO tbl_rfid_recibidas(entorno,canal,dispositivo,mensaje_id,huella,recibido_ms,instante_ms,
uid_tag,id_lector,bus_id_interno,lector_id_interno,anden_id_interno,codigo_bus_snapshot,placa_snapshot,
ramal_snapshot,codigo_anden_snapshot,tipo,recorrido_id,fase,anomalia,aplicada)
VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)
""",
                            entorno,
                            canal,
                            dispositivo,
                            mensaje,
                            hash,
                            System.currentTimeMillis(),
                            observado,
                            uid,
                            p.idLector(),
                            bus == null ? null : bus.get("id_interno"),
                            punto == null ? null : punto.get("lector_id_interno"),
                            punto == null ? null : punto.get("id_interno"),
                            bus == null ? null : bus.get("id"),
                            bus == null ? null : bus.get("placa"),
                            bus == null ? null : bus.get("ramal"),
                            punto == null ? null : punto.get("id_anden"),
                            tipo,
                            recorrido,
                            p.fase(),
                            anomalias.isEmpty() ? null : String.join(";", anomalias),
                            aplicada ? 1 : 0);
                    var guardada =
                            SqlBackend.fila(
                                    con,
                                    "SELECT * FROM tbl_rfid_recibidas WHERE entorno=? AND"
                                            + " dispositivo=? AND mensaje_id=?",
                                    entorno,
                                    dispositivo,
                                    mensaje);
                    DespachoBackend.confirmar(con, guardada);
                    return respuesta(guardada, false);
                });
    }

    private Map<String, Object> respuesta(Map<String, Object> f, boolean duplicado) {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("mensajeId", f.get("mensaje_id"));
        r.put("orden", f.get("orden"));
        r.put("entorno", f.get("entorno"));
        r.put("canal", f.get("canal"));
        r.put("duplicado", duplicado);
        r.put("aplicada", SqlBackend.numero(f, "aplicada") == 1);
        r.put("anomalia", f.get("anomalia"));
        r.put("conservada", true);
        return r;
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
