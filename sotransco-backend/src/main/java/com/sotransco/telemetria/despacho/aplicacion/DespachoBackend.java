package com.sotransco.telemetria.despacho.aplicacion;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sotransco.telemetria.acceso.aplicacion.SesionesAcceso;
import com.sotransco.telemetria.infraestructura.sqlite.EsquemaBackend;
import com.sotransco.telemetria.infraestructura.sqlite.SqlBackend;
import com.sotransco.telemetria.web.FalloApi;

import org.springframework.stereotype.Service;

import java.sql.Connection;
import java.util.*;

/** Órdenes de operación real. Una orden nunca modifica la posición observada. */
@Service
public class DespachoBackend {
    public record Orden(
            String commandId,
            String busId,
            String accion,
            String destino,
            String motivo,
            String expectedVersion) {}

    private final ObjectMapper json;

    public DespachoBackend(EsquemaBackend esquema, ObjectMapper json) {
        this.json = json;
    }

    public static void inicializar(Connection con) throws Exception {
        SqlBackend.actualizar(
                con,
                """
CREATE TABLE IF NOT EXISTS tbl_despacho (
orden INTEGER PRIMARY KEY AUTOINCREMENT,command_id TEXT NOT NULL UNIQUE,huella TEXT NOT NULL,
actor TEXT NOT NULL,bus_id TEXT NOT NULL,recorrido TEXT,accion TEXT NOT NULL,origen TEXT,destino TEXT,
motivo TEXT NOT NULL,estado TEXT NOT NULL,detalle TEXT NOT NULL,creado_ms INTEGER NOT NULL,
resuelto_ms INTEGER,lectura_orden INTEGER)
""");
        SqlBackend.actualizar(
                con,
                "CREATE UNIQUE INDEX IF NOT EXISTS idx_despacho_pendiente ON tbl_despacho(bus_id)"
                        + " WHERE estado='PENDIENTE'");
    }

    public static String revision(Connection con) throws Exception {
        return SqlBackend.fila(
                        con,
                        """
SELECT (SELECT COALESCE(MAX(orden),0) FROM tbl_rfid_recibidas WHERE entorno='REAL') || ':' ||
(SELECT COALESCE(MAX(orden),0)||':'||COALESCE(SUM(COALESCE(resuelto_ms,0)),0) FROM tbl_despacho) || ':' ||
(SELECT COUNT(*)||':'||COALESCE(SUM(version),0) FROM tbl_mapeo_andenes) || ':' ||
(SELECT COUNT(*)||':'||COALESCE(SUM(version),0) FROM tbl_autobuses) revision
""")
                .get("revision")
                .toString();
    }

    public Map<String, Object> estado() {
        return SqlBackend.tx(
                con ->
                        Map.of(
                                "revision",
                                revision(con),
                                "unidades",
                                SqlBackend.filas(
                                        con,
                                        """
SELECT a.id,a.placa,a.ramal,e.estado,e.ultimo_ms,e.recorrido_id,m.id_anden origen,m.grupo,
a.id_interno interno FROM tbl_estado_observado e JOIN tbl_autobuses a ON a.id_interno=e.bus_id_interno
LEFT JOIN tbl_mapeo_andenes m ON m.id_interno=e.anden_id_interno
WHERE e.entorno='REAL' AND e.canal='REAL' AND e.estado<>'FUERA' AND a.activo=1 ORDER BY a.id
"""),
                                "posiciones",
                                SqlBackend.filas(
                                        con,
                                        """
SELECT m.id_anden,m.capacidad,m.grupo,r.ramal FROM tbl_mapeo_andenes m
JOIN tbl_anden_ramal r ON r.anden_id_interno=m.id_interno
JOIN tbl_lectores l ON l.id_interno=m.lector_id_interno WHERE m.activo=1 AND l.activo=1 ORDER BY m.id_anden
"""),
                                "ordenes",
                                SqlBackend.filas(
                                        con,
                                        "SELECT * FROM tbl_despacho WHERE estado='PENDIENTE' OR"
                                            + " orden IN (SELECT orden FROM tbl_despacho ORDER BY"
                                            + " orden DESC LIMIT 50) ORDER BY (estado='PENDIENTE')"
                                            + " DESC,orden DESC")));
    }

    public Map<String, Object> buscar(String id) {
        return SqlBackend.tx(
                con -> {
                    var orden =
                            SqlBackend.fila(
                                    con, "SELECT * FROM tbl_despacho WHERE command_id=?", id);
                    if (orden == null)
                        throw new FalloApi(404, "ORDEN_NO_ENCONTRADA", "No se encontró la orden");
                    return orden;
                });
    }

    public Map<String, Object> ordenar(Orden p, String actor) {
        if (p == null
                || p.commandId() == null
                || p.commandId().length() > 100
                || p.commandId().isBlank()
                || p.busId() == null
                || p.busId().length() > 100
                || p.motivo() == null
                || p.motivo().isBlank()
                || p.motivo().length() > 500
                || !Set.of("REASIGNAR", "LIBERAR_EXTERIOR")
                        .contains(p.accion() == null ? "" : p.accion())
                || p.expectedVersion() == null
                || p.expectedVersion().length() > 200
                || (p.destino() != null && p.destino().length() > 100))
            throw FalloApi.invalido(
                    "Identidad, unidad, acción, motivo y versión válidos son obligatorios");
        final String hash;
        try {
            hash = SesionesAcceso.hash(json.writeValueAsString(Arrays.asList(actor, p)));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
        return SqlBackend.escritura(
                con -> {
                    var previa =
                            SqlBackend.fila(
                                    con,
                                    "SELECT * FROM tbl_despacho WHERE command_id=?",
                                    p.commandId());
                    if (previa != null) {
                        if (!hash.equals(previa.get("huella")))
                            throw FalloApi.conflicto("commandId reutilizado con otro contenido");
                        return previa;
                    }
                    var unidad =
                            SqlBackend.fila(
                                    con,
                                    """
SELECT a.*,e.anden_id_interno,e.ultimo_ms,e.recorrido_id,e.estado observado,m.grupo
FROM tbl_autobuses a LEFT JOIN tbl_estado_observado e
ON e.bus_id_interno=a.id_interno AND e.entorno='REAL' AND e.canal='REAL'
LEFT JOIN tbl_mapeo_andenes m ON m.id_interno=e.anden_id_interno WHERE a.id=?
""",
                                    p.busId());
                    String rechazo = null;
                    String destino = null;
                    long ahora = System.currentTimeMillis();
                    if (!revision(con).equals(p.expectedVersion()))
                        rechazo = "El estado cambió; actualiza antes de emitir una nueva orden";
                    else if (SqlBackend.numero(
                                    SqlBackend.fila(
                                            con,
                                            "SELECT COUNT(*) n FROM tbl_despacho WHERE"
                                                    + " estado='PENDIENTE'"),
                                    "n")
                            >= 128)
                        rechazo =
                                "Hay 128 órdenes pendientes; resuelve las existentes antes de"
                                        + " emitir otra";
                    else if (unidad == null
                            || SqlBackend.numero(unidad, "activo") != 1
                            || unidad.get("ultimo_ms") == null
                            || "FUERA".equals(unidad.get("observado")))
                        rechazo = "La unidad no tiene un recorrido real activo";
                    else if (ahora - SqlBackend.numero(unidad, "ultimo_ms")
                            > Long.getLong("telemetria.rfid.vigenciaMs", 90000L))
                        rechazo = "La observación de la unidad está desactualizada";
                    else if (SqlBackend.fila(
                                    con,
                                    "SELECT orden FROM tbl_despacho WHERE bus_id=? AND"
                                            + " estado='PENDIENTE'",
                                    unidad.get("id_interno"))
                            != null) rechazo = "La unidad ya tiene una orden pendiente";
                    else if (!Set.of("EN_POSICION", "EN_TERMINAL", "EN_ESPERA_ANDEN")
                            .contains(unidad.get("observado").toString()))
                        rechazo = "La unidad tiene servicio o descanso en curso";
                    else if (p.accion().equals("LIBERAR_EXTERIOR")) {
                        if (!Set.of("IDA", "REGRESO").contains(String.valueOf(unidad.get("grupo"))))
                            rechazo = "La unidad no ocupa una posición exterior";
                        if (p.destino() != null && !p.destino().isBlank())
                            rechazo = "La liberación no admite destino";
                    } else {
                        var punto =
                                SqlBackend.fila(
                                        con,
                                        """
SELECT m.* FROM tbl_mapeo_andenes m JOIN tbl_lectores l ON l.id_interno=m.lector_id_interno
JOIN tbl_anden_ramal r ON r.anden_id_interno=m.id_interno
WHERE m.id_anden=? AND m.activo=1 AND l.activo=1 AND r.ramal=?
""",
                                        p.destino(),
                                        unidad.get("ramal"));
                        if (punto == null)
                            rechazo = "El destino no está activo o no admite la ruta";
                        else {
                            destino = punto.get("id_interno").toString();
                            if (destino.equals(unidad.get("anden_id_interno")))
                                rechazo = "La unidad ya ocupa ese destino";
                            var ultima =
                                    SqlBackend.fila(
                                            con,
                                            "SELECT MAX(instante_ms) instante FROM"
                                                    + " tbl_rfid_recibidas WHERE entorno='REAL' AND"
                                                    + " canal='REAL' AND anden_id_interno=? AND"
                                                    + " aplicada=1",
                                            destino);
                            if (ultima.get("instante") == null
                                    || ahora - SqlBackend.numero(ultima, "instante")
                                            > Long.getLong("telemetria.rfid.vigenciaMs", 90000L))
                                rechazo = "El destino no tiene ocupación confirmada recientemente";
                            long ocupados =
                                    SqlBackend.numero(
                                            SqlBackend.fila(
                                                    con,
                                                    "SELECT COUNT(*) n FROM tbl_estado_observado"
                                                        + " WHERE entorno='REAL' AND canal='REAL'"
                                                        + " AND anden_id_interno=?",
                                                    destino),
                                            "n");
                            long reservados =
                                    SqlBackend.numero(
                                            SqlBackend.fila(
                                                    con,
                                                    "SELECT COUNT(*) n FROM tbl_despacho WHERE"
                                                            + " destino=? AND estado='PENDIENTE'",
                                                    destino),
                                            "n");
                            if (ocupados + reservados >= SqlBackend.numero(punto, "capacidad"))
                                rechazo =
                                        "El destino no tiene capacidad disponible, incluidas las"
                                                + " órdenes pendientes";
                        }
                    }
                    SqlBackend.actualizar(
                            con,
                            """
INSERT INTO tbl_despacho(command_id,huella,actor,bus_id,recorrido,accion,origen,destino,motivo,estado,detalle,creado_ms,resuelto_ms)
VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)
""",
                            p.commandId(),
                            hash,
                            actor,
                            unidad == null ? p.busId() : unidad.get("id_interno"),
                            unidad == null ? null : unidad.get("recorrido_id"),
                            p.accion(),
                            unidad == null ? null : unidad.get("anden_id_interno"),
                            destino,
                            p.motivo().trim(),
                            rechazo == null ? "PENDIENTE" : "RECHAZADA",
                            rechazo == null
                                    ? "Orden registrada. Coordina el movimiento con el conductor;"
                                            + " pendiente de confirmación RFID"
                                    : rechazo,
                            ahora,
                            rechazo == null ? null : ahora);
                    return SqlBackend.fila(
                            con, "SELECT * FROM tbl_despacho WHERE command_id=?", p.commandId());
                });
    }

    public Map<String, Object> cancelar(String id, String actor) {
        return SqlBackend.escritura(
                con -> {
                    var orden =
                            SqlBackend.fila(
                                    con, "SELECT * FROM tbl_despacho WHERE command_id=?", id);
                    if (orden == null)
                        throw new FalloApi(404, "ORDEN_NO_ENCONTRADA", "No se encontró la orden");
                    if ("PENDIENTE".equals(orden.get("estado")))
                        SqlBackend.actualizar(
                                con,
                                "UPDATE tbl_despacho SET estado='CANCELADA',detalle=?,resuelto_ms=?"
                                        + " WHERE command_id=?",
                                "Cancelada por " + actor,
                                System.currentTimeMillis(),
                                id);
                    return SqlBackend.fila(
                            con, "SELECT * FROM tbl_despacho WHERE command_id=?", id);
                });
    }

    /** Called in the same transaction as the real applied RFID observation. */
    public static void confirmar(Connection con, Map<String, Object> lectura) throws Exception {
        if (!"REAL".equals(lectura.get("entorno")) || SqlBackend.numero(lectura, "aplicada") != 1)
            return;
        var orden =
                SqlBackend.fila(
                        con,
                        "SELECT * FROM tbl_despacho WHERE bus_id=? AND estado='PENDIENTE'",
                        lectura.get("bus_id_interno"));
        if (orden == null
                || SqlBackend.numero(lectura, "instante_ms")
                        < SqlBackend.numero(orden, "creado_ms")) return;
        String estado = null;
        boolean mismo = Objects.equals(orden.get("recorrido"), lectura.get("recorrido_id"));
        String tipo = lectura.get("tipo").toString();
        if (!mismo) estado = "DESVIADA";
        else if ("REASIGNAR".equals(orden.get("accion")) && tipo.equals("ENTRADA_POSICION"))
            estado =
                    Objects.equals(orden.get("destino"), lectura.get("anden_id_interno"))
                            ? "CONFIRMADA"
                            : "DESVIADA";
        else if ("LIBERAR_EXTERIOR".equals(orden.get("accion"))
                && tipo.equals("SALIDA_POSICION")
                && Objects.equals(orden.get("origen"), lectura.get("anden_id_interno")))
            estado = "CONFIRMADA";
        else if (tipo.equals("SALIDA_SISTEMA")
                || ("LIBERAR_EXTERIOR".equals(orden.get("accion"))
                        && tipo.equals("ENTRADA_POSICION"))) estado = "DESVIADA";
        if (estado != null)
            SqlBackend.actualizar(
                    con,
                    "UPDATE tbl_despacho SET estado=?,detalle=?,resuelto_ms=?,lectura_orden=? WHERE"
                            + " command_id=?",
                    estado,
                    estado.equals("CONFIRMADA")
                            ? "Movimiento confirmado por RFID"
                            : "La observación difiere de la orden; revisar operación",
                    System.currentTimeMillis(),
                    lectura.get("orden"),
                    orden.get("command_id"));
    }
}
