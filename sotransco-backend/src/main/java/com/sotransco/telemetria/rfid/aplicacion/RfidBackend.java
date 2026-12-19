package com.sotransco.telemetria.rfid.aplicacion;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sotransco.telemetria.acceso.aplicacion.SesionesAcceso;
import com.sotransco.telemetria.despacho.aplicacion.DespachoBackend;
import com.sotransco.telemetria.infraestructura.sqlite.EsquemaBackend;
import com.sotransco.telemetria.infraestructura.sqlite.SqlBackend;
import com.sotransco.telemetria.rfid.dominio.ReglasIntercambio;
import com.sotransco.telemetria.web.FalloApi;

import org.springframework.stereotype.Service;

import java.time.*;
import java.util.*;

@Service
public class RfidBackend {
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

    public RfidBackend(EsquemaBackend esquema, ObjectMapper json) {
        this.json = json;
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
                                anomalias.addAll(
                                        ReglasIntercambio.validar(
                                                inicio,
                                                recorrido,
                                                posicion,
                                                recorridoAnterior,
                                                estado == null
                                                        ? null
                                                        : SqlBackend.texto(
                                                                estado, "anden_id_interno"),
                                                estado == null
                                                        ? null
                                                        : String.valueOf(estado.get("estado"))));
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
}
