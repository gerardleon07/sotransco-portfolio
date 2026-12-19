package com.sotransco.telemetria.administracion.sqlite;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sotransco.telemetria.infraestructura.sqlite.EsquemaBackend;
import com.sotransco.telemetria.infraestructura.sqlite.SqlBackend;
import com.sotransco.telemetria.operacion.dominio.ConfiguracionOperacion;
import com.sotransco.telemetria.operacion.dominio.Ramal;
import com.sotransco.telemetria.web.FalloApi;

import org.springframework.stereotype.Repository;

import java.sql.*;
import java.time.Instant;
import java.util.*;

@Repository
public class SettingsDAO {
    private final ObjectMapper json;

    public SettingsDAO(EsquemaBackend esquema, ObjectMapper json) {
        this.json = json;
    }

    public record BusCambio(
            String codigo,
            String nombre,
            String placa,
            String uidTag,
            String ramal,
            Integer capacidad,
            Boolean activo,
            Long version) {}

    public record LectorCambio(Integer numero, String nombre, Boolean activo, Long version) {}

    public record AndenCambio(
            String codigo,
            String nombre,
            String lectorId,
            String grupo,
            Integer capacidad,
            List<String> ramales,
            Boolean activo,
            Long version) {}

    public record ParametrosCambio(
            Double umbralDescansoCortoMinutos, Double salidaTrasLlegadaMinutos, Long version) {}

    public record ConductorCambio(
            String nombre, String documento, String telefono, Boolean activo, Long version) {}

    public record AsignacionConductor(String conductorId, String autobusId, Long desdeMs) {}

    public ConfiguracionOperacion configuracion() {
        return SqlBackend.tx(
                con -> {
                    var p = SqlBackend.fila(con, "SELECT * FROM tbl_parametros_app WHERE id=1");
                    List<ConfiguracionOperacion.Punto> puntos = new ArrayList<>();
                    for (var a :
                            SqlBackend.filas(
                                    con,
                                    """
SELECT m.* FROM tbl_mapeo_andenes m JOIN tbl_lectores l ON l.id_interno=m.lector_id_interno
WHERE m.activo=1 AND l.activo=1 ORDER BY m.id_lector
""")) {
                        Set<String> ramales = new LinkedHashSet<>();
                        for (var f :
                                SqlBackend.filas(
                                        con,
                                        "SELECT ramal FROM tbl_anden_ramal WHERE anden_id_interno=?"
                                                + " ORDER BY ramal",
                                        a.get("id_interno")))
                            ramales.add(f.get("ramal").toString());
                        puntos.add(
                                new ConfiguracionOperacion.Punto(
                                        a.get("id_interno").toString(),
                                        a.get("id_anden").toString(),
                                        ((Number) a.get("id_lector")).intValue(),
                                        a.get("grupo").toString(),
                                        ((Number) a.get("capacidad")).intValue(),
                                        Set.copyOf(ramales)));
                    }
                    return new ConfiguracionOperacion(
                            ((Number) p.get("umbral")).doubleValue(),
                            ((Number) p.get("desfase")).doubleValue(),
                            puntos);
                });
    }

    private Map<String, Object> busDTO(Map<String, Object> f) {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("idInterno", f.get("id_interno"));
        r.put("codigo", f.containsKey("codigo") ? f.get("codigo") : f.get("id"));
        r.put("nombre", f.get("nombre_visible"));
        r.put("placa", f.get("placa"));
        r.put("uidTag", f.get("uid_tag"));
        r.put("ramal", f.get("ramal"));
        r.put("capacidad", f.get("capacidad"));
        r.put("activo", SqlBackend.numero(f, "activo") == 1);
        r.put("version", f.get("version"));
        return r;
    }

    private Map<String, Object> lectorDTO(Map<String, Object> f) {
        return Map.of(
                "idInterno",
                f.get("id_interno"),
                "numero",
                f.get("numero"),
                "nombre",
                f.get("nombre"),
                "activo",
                SqlBackend.numero(f, "activo") == 1,
                "version",
                f.get("version"));
    }

    private Map<String, Object> andenDTO(Map<String, Object> f) {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("idInterno", f.get("id_interno"));
        r.put("codigo", f.get("id_anden"));
        r.put("nombre", f.get("nombre_visible"));
        r.put("idLector", f.get("id_lector"));
        r.put("lectorId", f.get("lector_id_interno"));
        r.put("grupo", f.get("grupo"));
        r.put("capacidad", f.get("capacidad"));
        r.put("ramales", f.get("ramales"));
        r.put("activo", SqlBackend.numero(f, "activo") == 1);
        r.put("version", f.get("version"));
        return r;
    }

    public Map<String, Object> listar() {
        return SqlBackend.tx(
                con -> {
                    Map<String, Object> r = new LinkedHashMap<>();
                    r.put(
                            "autobuses",
                            SqlBackend.filas(
                                            con,
                                            "SELECT id_interno,id"
                                                + " codigo,nombre_visible,placa,uid_tag,ramal,capacidad,activo,version"
                                                + " FROM tbl_autobuses ORDER BY id")
                                    .stream()
                                    .map(this::busDTO)
                                    .toList());
                    var andenes =
                            SqlBackend.filas(
                                    con, "SELECT * FROM tbl_mapeo_andenes ORDER BY id_lector");
                    for (var a : andenes)
                        a.put(
                                "ramales",
                                SqlBackend.filas(
                                                con,
                                                "SELECT ramal FROM tbl_anden_ramal WHERE"
                                                        + " anden_id_interno=? ORDER BY ramal",
                                                a.get("id_interno"))
                                        .stream()
                                        .map(f -> f.get("ramal"))
                                        .toList());
                    r.put("andenes", andenes.stream().map(this::andenDTO).toList());
                    r.put(
                            "lectores",
                            SqlBackend.filas(con, "SELECT * FROM tbl_lectores ORDER BY numero")
                                    .stream()
                                    .map(this::lectorDTO)
                                    .toList());
                    r.put(
                            "parametros",
                            SqlBackend.fila(
                                    con,
                                    "SELECT umbral umbralDescansoCortoMinutos,desfase"
                                            + " salidaTrasLlegadaMinutos,version FROM"
                                            + " tbl_parametros_app WHERE id=1"));
                    r.put(
                            "ramales",
                            Arrays.stream(Ramal.values())
                                    .map(
                                            ramal ->
                                                    Map.of(
                                                            "id",
                                                            ramal.name(),
                                                            "nombre",
                                                            ramal.getCodigo()))
                                    .toList());
                    r.put(
                            "conductores",
                            SqlBackend.filas(
                                            con,
                                            """
SELECT c.id_interno,c.nombre,c.documento,c.telefono,c.activo,c.version,
       ca.autobus_id_interno,ca.desde_ms,ca.hasta_ms,a.id codigo_autobus
FROM tbl_conductores c
LEFT JOIN tbl_conductor_autobus ca ON ca.conductor_id_interno=c.id_interno AND ca.hasta_ms IS NULL
LEFT JOIN tbl_autobuses a ON a.id_interno=ca.autobus_id_interno
ORDER BY c.nombre
""")
                                    .stream()
                                    .map(
                                            f -> {
                                                Map<String, Object> conductor =
                                                        new LinkedHashMap<>();
                                                conductor.put("idInterno", f.get("id_interno"));
                                                conductor.put("nombre", f.get("nombre"));
                                                conductor.put("documento", f.get("documento"));
                                                conductor.put("telefono", f.get("telefono"));
                                                conductor.put(
                                                        "activo",
                                                        SqlBackend.numero(f, "activo") == 1);
                                                conductor.put("version", f.get("version"));
                                                conductor.put(
                                                        "autobusId", f.get("autobus_id_interno"));
                                                conductor.put(
                                                        "autobusCodigo", f.get("codigo_autobus"));
                                                conductor.put("desdeMs", f.get("desde_ms"));
                                                conductor.put("hastaMs", f.get("hasta_ms"));
                                                return conductor;
                                            })
                                    .toList());
                    return r;
                });
    }

    private void sinOperacionReal(Connection con) throws SQLException {
        var activa =
                SqlBackend.fila(
                        con,
                        "SELECT bus_id_interno FROM tbl_estado_observado WHERE estado<>'FUERA'"
                                + " LIMIT 1");
        if (activa != null)
            throw FalloApi.conflicto(
                    "Hay recorridos observados activos. Cierra la operación antes de modificar el"
                            + " catálogo");
    }

    private String texto(String valor, String nombre, int max) {
        if (valor == null || valor.isBlank() || valor.length() > max)
            throw FalloApi.invalido(nombre + " requerido; máximo " + max + " caracteres");
        return valor.trim();
    }

    private void version(Map<String, Object> actual, Long version) {
        if (actual == null) throw new FalloApi(404, "NO_ENCONTRADO", "Registro inexistente");
        if (version == null || SqlBackend.numero(actual, "version") != version)
            throw FalloApi.conflicto("La versión cambió; recarga Settings antes de guardar");
    }

    private void auditar(
            Connection con, String actor, String entidad, String id, Object antes, Object despues)
            throws Exception {
        SqlBackend.actualizar(
                con,
                "INSERT INTO"
                        + " tbl_auditoria_settings(instante,actor,entidad,id_interno,antes,despues)"
                        + " VALUES (?,?,?,?,?,?)",
                Instant.now().toString(),
                actor,
                entidad,
                id,
                antes == null ? null : json.writeValueAsString(antes),
                json.writeValueAsString(despues));
    }

    public Map<String, Object> bus(String id, BusCambio c, String actor) {
        String codigo = texto(c.codigo(), "codigo", 60),
                nombre = texto(c.nombre(), "nombre", 120),
                placa = texto(c.placa(), "placa", 40),
                uid = texto(c.uidTag(), "uidTag", 128);
        try {
            Ramal.valueOf(c.ramal());
        } catch (Exception ex) {
            throw FalloApi.invalido("Ramal no reconocido");
        }
        if (c.capacidad() == null || c.capacidad() < 1 || c.capacidad() > 300 || c.activo() == null)
            throw FalloApi.invalido("Capacidad o activo inválidos");
        final String interno = id == null ? UUID.randomUUID().toString() : id;
        return SqlBackend.tx(
                con -> {
                    sinOperacionReal(con);
                    var antes =
                            id == null
                                    ? null
                                    : SqlBackend.fila(
                                            con,
                                            "SELECT * FROM tbl_autobuses WHERE id_interno=?",
                                            id);
                    if (id != null) version(antes, c.version());
                    var duplicado =
                            SqlBackend.fila(
                                    con,
                                    "SELECT id_interno FROM tbl_autobuses WHERE (id=? COLLATE"
                                            + " NOCASE OR uid_tag=? OR placa=? COLLATE NOCASE) AND"
                                            + " id_interno<>?",
                                    codigo,
                                    uid,
                                    placa,
                                    interno);
                    if (duplicado != null)
                        throw FalloApi.conflicto("Código, UID o placa ya utilizados");
                    if (id == null)
                        SqlBackend.actualizar(
                                con,
                                """
INSERT INTO tbl_autobuses(id,id_interno,nombre_visible,placa,uid_tag,ramal,capacidad,activo,estado,version)
VALUES (?,?,?,?,?,?,?,?,'EN_CAMINO',0)
""",
                                codigo,
                                interno,
                                nombre,
                                placa,
                                uid,
                                c.ramal(),
                                c.capacidad(),
                                c.activo() ? 1 : 0);
                    else
                        SqlBackend.actualizar(
                                con,
                                "UPDATE tbl_autobuses SET"
                                    + " id=?,nombre_visible=?,placa=?,uid_tag=?,ramal=?,capacidad=?,activo=?,version=version+1"
                                    + " WHERE id_interno=?",
                                codigo,
                                nombre,
                                placa,
                                uid,
                                c.ramal(),
                                c.capacidad(),
                                c.activo() ? 1 : 0,
                                interno);
                    var despues =
                            SqlBackend.fila(
                                    con,
                                    "SELECT id_interno,id"
                                        + " codigo,nombre_visible,placa,uid_tag,ramal,capacidad,activo,version"
                                        + " FROM tbl_autobuses WHERE id_interno=?",
                                    interno);
                    auditar(con, actor, "AUTOBUS", interno, antes, despues);
                    return busDTO(despues);
                });
    }

    public Map<String, Object> lector(String id, LectorCambio c, String actor) {
        if (c.numero() == null || c.numero() < 1 || c.numero() > 65535 || c.activo() == null)
            throw FalloApi.invalido("Número de lector o activo inválidos");
        String nombre = texto(c.nombre(), "nombre", 120),
                interno = id == null ? UUID.randomUUID().toString() : id;
        return SqlBackend.tx(
                con -> {
                    sinOperacionReal(con);
                    var antes =
                            id == null
                                    ? null
                                    : SqlBackend.fila(
                                            con,
                                            "SELECT * FROM tbl_lectores WHERE id_interno=?",
                                            id);
                    if (id != null) version(antes, c.version());
                    if (SqlBackend.fila(
                                    con,
                                    "SELECT id_interno FROM tbl_lectores WHERE numero=? AND"
                                            + " id_interno<>?",
                                    c.numero(),
                                    interno)
                            != null) throw FalloApi.conflicto("Número de lector ya utilizado");
                    if (id == null)
                        SqlBackend.actualizar(
                                con,
                                "INSERT INTO tbl_lectores(id_interno,numero,nombre,activo) VALUES"
                                        + " (?,?,?,?)",
                                interno,
                                c.numero(),
                                nombre,
                                c.activo() ? 1 : 0);
                    else {
                        SqlBackend.actualizar(
                                con,
                                "UPDATE tbl_lectores SET"
                                        + " numero=?,nombre=?,activo=?,version=version+1 WHERE"
                                        + " id_interno=?",
                                c.numero(),
                                nombre,
                                c.activo() ? 1 : 0,
                                interno);
                        SqlBackend.actualizar(
                                con,
                                "UPDATE tbl_mapeo_andenes SET id_lector=?,version=version+1 WHERE"
                                        + " lector_id_interno=?",
                                c.numero(),
                                interno);
                    }
                    var despues =
                            SqlBackend.fila(
                                    con, "SELECT * FROM tbl_lectores WHERE id_interno=?", interno);
                    auditar(con, actor, "LECTOR", interno, antes, despues);
                    return lectorDTO(despues);
                });
    }

    public Map<String, Object> anden(String id, AndenCambio c, String actor) {
        String codigo = texto(c.codigo(), "codigo", 60), nombre = texto(c.nombre(), "nombre", 120);
        if (c.capacidad() == null || c.capacidad() < 1 || c.capacidad() > 100 || c.activo() == null)
            throw FalloApi.invalido("Capacidad o activo inválidos");
        Set<String> permitidos =
                ConfiguracionOperacion.ramalesGrupo(c.grupo() == null ? "" : c.grupo());
        if (permitidos.isEmpty()
                || c.ramales() == null
                || c.ramales().isEmpty()
                || !permitidos.containsAll(c.ramales()))
            throw FalloApi.invalido("Grupo o ramales incompatibles con las reglas de circulación");
        if (codigo.toUpperCase(Locale.ROOT).startsWith("BAHIA_")
                || codigo.toUpperCase(Locale.ROOT).startsWith("FILA_")
                || codigo.equalsIgnoreCase("FUERA"))
            throw FalloApi.invalido("Código reservado para ubicaciones lógicas");
        String interno = id == null ? UUID.randomUUID().toString() : id;
        return SqlBackend.tx(
                con -> {
                    sinOperacionReal(con);
                    var antes =
                            id == null
                                    ? null
                                    : SqlBackend.fila(
                                            con,
                                            "SELECT * FROM tbl_mapeo_andenes WHERE id_interno=?",
                                            id);
                    if (id != null) {
                        version(antes, c.version());
                        antes.put(
                                "ramales",
                                SqlBackend.filas(
                                                con,
                                                "SELECT ramal FROM tbl_anden_ramal WHERE"
                                                        + " anden_id_interno=? ORDER BY ramal",
                                                id)
                                        .stream()
                                        .map(f -> f.get("ramal"))
                                        .toList());
                    }
                    var lector =
                            SqlBackend.fila(
                                    con,
                                    "SELECT * FROM tbl_lectores WHERE id_interno=?",
                                    c.lectorId());
                    if (lector == null || (c.activo() && SqlBackend.numero(lector, "activo") != 1))
                        throw FalloApi.invalido("Selecciona un lector activo existente");
                    if (SqlBackend.fila(
                                    con,
                                    "SELECT id_interno FROM tbl_mapeo_andenes WHERE (id_anden=?"
                                            + " COLLATE NOCASE OR lector_id_interno=?) AND"
                                            + " id_interno<>?",
                                    codigo,
                                    c.lectorId(),
                                    interno)
                            != null)
                        throw FalloApi.conflicto("Código o lector ya asignados a otro andén");
                    if (id == null)
                        SqlBackend.actualizar(
                                con,
                                """
INSERT INTO tbl_mapeo_andenes(id_anden,id_interno,nombre_visible,id_lector,lector_id_interno,grupo,capacidad,activo)
VALUES (?,?,?,?,?,?,?,?)
""",
                                codigo,
                                interno,
                                nombre,
                                lector.get("numero"),
                                c.lectorId(),
                                c.grupo(),
                                c.capacidad(),
                                c.activo() ? 1 : 0);
                    else
                        SqlBackend.actualizar(
                                con,
                                "UPDATE tbl_mapeo_andenes SET"
                                    + " id_anden=?,nombre_visible=?,id_lector=?,lector_id_interno=?,grupo=?,capacidad=?,activo=?,version=version+1"
                                    + " WHERE id_interno=?",
                                codigo,
                                nombre,
                                lector.get("numero"),
                                c.lectorId(),
                                c.grupo(),
                                c.capacidad(),
                                c.activo() ? 1 : 0,
                                interno);
                    SqlBackend.actualizar(
                            con, "DELETE FROM tbl_anden_ramal WHERE anden_id_interno=?", interno);
                    for (String ramal : new LinkedHashSet<>(c.ramales()))
                        SqlBackend.actualizar(
                                con, "INSERT INTO tbl_anden_ramal VALUES (?,?)", interno, ramal);
                    var despues =
                            SqlBackend.fila(
                                    con,
                                    "SELECT * FROM tbl_mapeo_andenes WHERE id_interno=?",
                                    interno);
                    despues.put("ramales", c.ramales());
                    auditar(con, actor, "ANDEN", interno, antes, despues);
                    return andenDTO(despues);
                });
    }

    public Map<String, Object> parametros(ParametrosCambio c, String actor) {
        if (c.umbralDescansoCortoMinutos() == null
                || !Double.isFinite(c.umbralDescansoCortoMinutos())
                || c.umbralDescansoCortoMinutos() < 0
                || c.salidaTrasLlegadaMinutos() == null
                || !Double.isFinite(c.salidaTrasLlegadaMinutos())
                || c.salidaTrasLlegadaMinutos() <= 0)
            throw FalloApi.invalido("Parámetros de tiempo inválidos");
        return SqlBackend.tx(
                con -> {
                    var antes = SqlBackend.fila(con, "SELECT * FROM tbl_parametros_app WHERE id=1");
                    version(antes, c.version());
                    SqlBackend.actualizar(
                            con,
                            "UPDATE tbl_parametros_app SET umbral=?,desfase=?,version=version+1"
                                    + " WHERE id=1",
                            c.umbralDescansoCortoMinutos(),
                            c.salidaTrasLlegadaMinutos());
                    var despues =
                            SqlBackend.fila(
                                    con,
                                    "SELECT umbral umbralDescansoCortoMinutos,desfase"
                                            + " salidaTrasLlegadaMinutos,version FROM"
                                            + " tbl_parametros_app WHERE id=1");
                    auditar(con, actor, "PARAMETROS", "1", antes, despues);
                    return despues;
                });
    }

    public List<Map<String, Object>> auditoria() {
        return SqlBackend.tx(
                con ->
                        SqlBackend.filas(
                                con,
                                "SELECT * FROM tbl_auditoria_settings ORDER BY id DESC LIMIT 100"));
    }

    public Map<String, Object> conductor(String id, ConductorCambio c, String actor) {
        String nombre = texto(c.nombre(), "nombre", 120);
        if (c.activo() == null) throw FalloApi.invalido("activo requerido");
        String interno = id == null ? UUID.randomUUID().toString() : id;
        return SqlBackend.tx(
                con -> {
                    sinOperacionReal(con);
                    Map<String, Object> antes =
                            id == null
                                    ? null
                                    : SqlBackend.fila(
                                            con,
                                            "SELECT * FROM tbl_conductores WHERE id_interno=?",
                                            id);
                    if (id != null) version(antes, c.version());
                    if (id == null)
                        SqlBackend.actualizar(
                                con,
                                "INSERT INTO"
                                    + " tbl_conductores(id_interno,nombre,documento,telefono,activo)"
                                    + " VALUES (?,?,?,?,?)",
                                interno,
                                nombre,
                                c.documento(),
                                c.telefono(),
                                c.activo() ? 1 : 0);
                    else
                        SqlBackend.actualizar(
                                con,
                                "UPDATE tbl_conductores SET"
                                    + " nombre=?,documento=?,telefono=?,activo=?,version=version+1"
                                    + " WHERE id_interno=?",
                                nombre,
                                c.documento(),
                                c.telefono(),
                                c.activo() ? 1 : 0,
                                interno);
                    var despues =
                            SqlBackend.fila(
                                    con,
                                    "SELECT * FROM tbl_conductores WHERE id_interno=?",
                                    interno);
                    auditar(con, actor, "CONDUCTOR", interno, antes, despues);
                    Map<String, Object> respuesta = new LinkedHashMap<>();
                    respuesta.put("idInterno", despues.get("id_interno"));
                    respuesta.put("nombre", despues.get("nombre"));
                    respuesta.put("documento", despues.get("documento"));
                    respuesta.put("telefono", despues.get("telefono"));
                    respuesta.put("activo", SqlBackend.numero(despues, "activo") == 1);
                    respuesta.put("version", despues.get("version"));
                    return respuesta;
                });
    }

    public Map<String, Object> asignarConductor(AsignacionConductor c, String actor) {
        if (c.conductorId() == null || c.autobusId() == null)
            throw FalloApi.invalido("Conductor y unidad requeridos");
        long desde = c.desdeMs() == null ? System.currentTimeMillis() : c.desdeMs();
        if (desde < 0) throw FalloApi.invalido("desdeMs inválido");
        return SqlBackend.tx(
                con -> {
                    sinOperacionReal(con);
                    if (SqlBackend.fila(
                                    con,
                                    "SELECT id_interno FROM tbl_conductores WHERE id_interno=? AND"
                                            + " activo=1",
                                    c.conductorId())
                            == null)
                        throw new FalloApi(
                                404, "CONDUCTOR_NO_ENCONTRADO", "Conductor activo inexistente");
                    if (SqlBackend.fila(
                                    con,
                                    "SELECT id_interno FROM tbl_autobuses WHERE id_interno=? AND"
                                            + " activo=1",
                                    c.autobusId())
                            == null)
                        throw new FalloApi(
                                404, "AUTOBUS_NO_ENCONTRADO", "Unidad activa inexistente");
                    SqlBackend.actualizar(
                            con,
                            "UPDATE tbl_conductor_autobus SET hasta_ms=? WHERE autobus_id_interno=?"
                                    + " AND hasta_ms IS NULL",
                            desde,
                            c.autobusId());
                    SqlBackend.actualizar(
                            con,
                            "INSERT INTO"
                                + " tbl_conductor_autobus(conductor_id_interno,autobus_id_interno,desde_ms)"
                                + " VALUES (?,?,?)",
                            c.conductorId(),
                            c.autobusId(),
                            desde);
                    auditar(
                            con,
                            actor,
                            "ASIGNACION_CONDUCTOR",
                            c.conductorId() + "->" + c.autobusId(),
                            null,
                            c);
                    return Map.of(
                            "conductorId",
                            c.conductorId(),
                            "autobusId",
                            c.autobusId(),
                            "desdeMs",
                            desde);
                });
    }

    public Map<String, Object> desasignarConductor(
            String conductorId, String autobusId, String actor) {
        return SqlBackend.tx(
                con -> {
                    sinOperacionReal(con);
                    int n =
                            SqlBackend.actualizar(
                                    con,
                                    "UPDATE tbl_conductor_autobus SET hasta_ms=? WHERE"
                                            + " conductor_id_interno=? AND autobus_id_interno=? AND"
                                            + " hasta_ms IS NULL",
                                    System.currentTimeMillis(),
                                    conductorId,
                                    autobusId);
                    if (n == 0)
                        throw new FalloApi(
                                404, "ASIGNACION_NO_ENCONTRADA", "No existe una asignación activa");
                    auditar(
                            con,
                            actor,
                            "DESASIGNACION_CONDUCTOR",
                            conductorId + "->" + autobusId,
                            null,
                            Map.of("conductorId", conductorId, "autobusId", autobusId));
                    return Map.of(
                            "conductorId",
                            conductorId,
                            "autobusId",
                            autobusId,
                            "desasignada",
                            true);
                });
    }
}
