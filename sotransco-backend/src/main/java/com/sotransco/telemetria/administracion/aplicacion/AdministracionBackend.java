package com.sotransco.telemetria.administracion.aplicacion;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sotransco.telemetria.acceso.aplicacion.SesionesAcceso;
import com.sotransco.telemetria.infraestructura.sqlite.EsquemaBackend;
import com.sotransco.telemetria.infraestructura.sqlite.SqlBackend;
import com.sotransco.telemetria.web.FalloApi;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.sql.Connection;
import java.time.*;
import java.util.*;

@Service
public class AdministracionBackend {
    public record Global(
            String nombre,
            String logotipo,
            String zonaHoraria,
            String idioma,
            Boolean mantenimiento,
            Long version) {}

    public record Cuenta(
            String username,
            String nombre,
            String rol,
            Boolean activo,
            String password,
            Long version) {
        @Override
        public String toString() {
            return "Cuenta[credenciales protegidas]";
        }
    }

    public record Permisos(Boolean leer, Boolean editar, Boolean eliminar, Long version) {}

    private static final Set<String> ROLES = Set.of("ROLE_ADMIN", "ROLE_CONDUCTOR", "ROLE_DUENO");
    private static final String CAMPOS = "id,username,nombre,rol,activo,version";
    private final PasswordEncoder encoder;
    private final ObjectMapper json;

    public AdministracionBackend(
            EsquemaBackend esquema, PasswordEncoder encoder, ObjectMapper json) {
        this.encoder = encoder;
        this.json = json;
        SqlBackend.escritura(
                con -> {
                    SqlBackend.columna(con, "usuarios", "activo", "INTEGER NOT NULL DEFAULT 1");
                    SqlBackend.columna(con, "usuarios", "version", "INTEGER NOT NULL DEFAULT 0");
                    SqlBackend.actualizar(
                            con,
                            "CREATE TABLE IF NOT EXISTS tbl_config_global (id INTEGER PRIMARY KEY"
                                + " CHECK(id=1),nombre TEXT NOT NULL,logotipo TEXT NOT"
                                + " NULL,zonaHoraria TEXT NOT NULL,idioma TEXT NOT"
                                + " NULL,mantenimiento INTEGER NOT NULL,version INTEGER NOT NULL"
                                + " DEFAULT 0)");
                    SqlBackend.actualizar(
                            con,
                            "INSERT OR IGNORE INTO tbl_config_global VALUES"
                                    + " (1,'SOTRANSCO','','America/El_Salvador','es-SV',0,0)");
                    SqlBackend.actualizar(
                            con,
                            "CREATE TABLE IF NOT EXISTS tbl_roles_permisos (rol TEXT PRIMARY"
                                    + " KEY,leer INTEGER NOT NULL,editar INTEGER NOT NULL,eliminar"
                                    + " INTEGER NOT NULL,version INTEGER NOT NULL DEFAULT 0)");
                    for (String rol : ROLES)
                        SqlBackend.actualizar(
                                con,
                                "INSERT OR IGNORE INTO tbl_roles_permisos VALUES (?,1,1,1,0)",
                                rol);
                    return null;
                });
    }

    public Map<String, Object> global() {
        return SqlBackend.tx(
                con ->
                        SqlBackend.fila(
                                con,
                                "SELECT nombre,logotipo,zonaHoraria,idioma,mantenimiento,version"
                                        + " FROM tbl_config_global WHERE id=1"));
    }

    private void version(Map<String, Object> actual, Long version) {
        if (version == null || SqlBackend.numero(actual, "version") != version)
            throw FalloApi.conflicto("El registro cambió. Recarga antes de guardar.");
    }

    private String texto(String valor, int max, String campo) {
        if (valor == null || valor.isBlank() || valor.length() > max)
            throw FalloApi.invalido("Revisa el campo " + campo);
        return valor.trim();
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

    public Map<String, Object> guardarGlobal(Global c, String actor) {
        String nombre = texto(c.nombre(), 80, "nombre");
        try {
            ZoneId.of(c.zonaHoraria());
        } catch (Exception ex) {
            throw FalloApi.invalido("Zona horaria inválida");
        }
        if (!Set.of("es-SV", "en-US").contains(Objects.toString(c.idioma(), ""))
                || c.mantenimiento() == null)
            throw FalloApi.invalido("Idioma o mantenimiento inválido");
        String logo = Objects.toString(c.logotipo(), "").trim();
        if (!logo.isEmpty())
            try {
                URI u = URI.create(logo);
                if (logo.length() > 2048
                        || !"https".equals(u.getScheme())
                        || u.getHost() == null
                        || u.getUserInfo() != null) throw new IllegalArgumentException();
            } catch (Exception ex) {
                throw FalloApi.invalido("El logotipo debe ser una URL HTTPS válida");
            }
        return SqlBackend.escritura(
                con -> {
                    var antes = SqlBackend.fila(con, "SELECT * FROM tbl_config_global WHERE id=1");
                    version(antes, c.version());
                    SqlBackend.actualizar(
                            con,
                            "UPDATE tbl_config_global SET"
                                + " nombre=?,logotipo=?,zonaHoraria=?,idioma=?,mantenimiento=?,version=version+1"
                                + " WHERE id=1",
                            nombre,
                            logo,
                            c.zonaHoraria(),
                            c.idioma(),
                            c.mantenimiento() ? 1 : 0);
                    var despues =
                            SqlBackend.fila(
                                    con,
                                    "SELECT"
                                        + " nombre,logotipo,zonaHoraria,idioma,mantenimiento,version"
                                        + " FROM tbl_config_global WHERE id=1");
                    auditar(con, actor, "Configuración global", "1", antes, despues);
                    return despues;
                });
    }

    public List<Map<String, Object>> usuarios() {
        return SqlBackend.tx(
                con ->
                        SqlBackend.filas(
                                con, "SELECT " + CAMPOS + " FROM usuarios ORDER BY username"));
    }

    public Map<String, Object> guardarUsuario(Long id, Cuenta c, String actor) {
        String username = texto(c.username(), 100, "usuario"),
                nombre = texto(c.nombre(), 120, "nombre");
        if (!username.matches("[a-zA-Z0-9._@-]+")
                || !ROLES.contains(Objects.toString(c.rol(), ""))
                || c.activo() == null) throw FalloApi.invalido("Usuario, rol o estado inválido");
        boolean clave = c.password() != null && !c.password().isEmpty();
        if ((id == null && !clave)
                || (clave
                        && (c.password().length() < 12
                                || c.password()
                                                .getBytes(java.nio.charset.StandardCharsets.UTF_8)
                                                .length
                                        > 72)))
            throw FalloApi.invalido(
                    "La contraseña requiere al menos 12 caracteres y no puede superar 72 bytes"
                            + " UTF-8");
        String hash = clave ? encoder.encode(c.password()) : null;
        return SqlBackend.escritura(
                con -> {
                    var antes =
                            id == null
                                    ? null
                                    : SqlBackend.fila(
                                            con,
                                            "SELECT " + CAMPOS + " FROM usuarios WHERE id=?",
                                            id);
                    if (id != null && antes == null)
                        throw new FalloApi(404, "NO_EXISTE", "Usuario inexistente");
                    if (antes != null) {
                        version(antes, c.version());
                        if (!username.equals(antes.get("username")))
                            throw FalloApi.invalido(
                                    "El identificador de usuario no se puede cambiar");
                        if (actor.equals(username)
                                && (!c.activo() || !c.rol().equals(antes.get("rol"))))
                            throw FalloApi.invalido(
                                    "No puedes suspender tu cuenta ni cambiar tu propio rol");
                        if ("ROLE_ADMIN".equals(antes.get("rol"))
                                && (!c.activo() || !"ROLE_ADMIN".equals(c.rol()))
                                && SqlBackend.numero(
                                                SqlBackend.fila(
                                                        con,
                                                        "SELECT count(*) AS cantidad FROM usuarios"
                                                                + " WHERE rol='ROLE_ADMIN' AND"
                                                                + " activo=1"),
                                                "cantidad")
                                        <= 1)
                            throw FalloApi.invalido(
                                    "Debe permanecer al menos un administrador activo");
                        SqlBackend.actualizar(
                                con,
                                "UPDATE usuarios SET"
                                    + " nombre=?,rol=?,activo=?,password_hash=coalesce(?,password_hash),version=version+1"
                                    + " WHERE id=?",
                                nombre,
                                c.rol(),
                                c.activo() ? 1 : 0,
                                hash,
                                id);
                        if (clave || !c.activo() || !c.rol().equals(antes.get("rol")))
                            SqlBackend.actualizar(
                                    con,
                                    "DELETE FROM tbl_sesiones_acceso WHERE username=?",
                                    username);
                    } else {
                        if (SqlBackend.fila(
                                        con, "SELECT id FROM usuarios WHERE username=?", username)
                                != null) throw FalloApi.conflicto("El nombre de usuario ya existe");
                        SqlBackend.actualizar(
                                con,
                                "INSERT INTO usuarios(username,password_hash,nombre,rol,activo)"
                                        + " VALUES (?,?,?,?,?)",
                                username,
                                hash,
                                nombre,
                                c.rol(),
                                c.activo() ? 1 : 0);
                    }
                    var despues =
                            SqlBackend.fila(
                                    con,
                                    "SELECT " + CAMPOS + " FROM usuarios WHERE username=?",
                                    username);
                    auditar(con, actor, "Usuario", despues.get("id").toString(), antes, despues);
                    return despues;
                });
    }

    public List<Map<String, Object>> roles() {
        return SqlBackend.tx(
                con -> SqlBackend.filas(con, "SELECT * FROM tbl_roles_permisos ORDER BY rol"));
    }

    public Map<String, Object> guardarRol(String rol, Permisos c, String actor) {
        if (!ROLES.contains(rol) || c.leer() == null || c.editar() == null || c.eliminar() == null)
            throw FalloApi.invalido("Permisos inválidos");
        if ("ROLE_ADMIN".equals(rol))
            throw FalloApi.invalido("Los permisos del administrador están protegidos");
        if (!c.leer() && (c.editar() || c.eliminar()))
            throw FalloApi.invalido("Editar o eliminar requiere permiso de lectura");
        return SqlBackend.escritura(
                con -> {
                    var antes =
                            SqlBackend.fila(
                                    con, "SELECT * FROM tbl_roles_permisos WHERE rol=?", rol);
                    version(antes, c.version());
                    SqlBackend.actualizar(
                            con,
                            "UPDATE tbl_roles_permisos SET"
                                    + " leer=?,editar=?,eliminar=?,version=version+1 WHERE rol=?",
                            c.leer() ? 1 : 0,
                            c.editar() ? 1 : 0,
                            c.eliminar() ? 1 : 0,
                            rol);
                    var despues =
                            SqlBackend.fila(
                                    con, "SELECT * FROM tbl_roles_permisos WHERE rol=?", rol);
                    auditar(con, actor, "Permisos", rol, antes, despues);
                    return despues;
                });
    }

    public void autorizar(SesionesAcceso.Identidad identidad, String metodo, String ruta) {
        if ("ROLE_ADMIN".equals(identidad.rol())) return;
        if (ruta.startsWith("/api/settings"))
            throw new FalloApi(
                    403,
                    "ADMIN_REQUERIDO",
                    "Solo el administrador puede gestionar la configuración");
        if (ruta.equals("/api/auth/me") || ruta.equals("/api/auth/logout")) return;
        SqlBackend.tx(
                con -> {
                    if (SqlBackend.numero(
                                    SqlBackend.fila(
                                            con,
                                            "SELECT mantenimiento FROM tbl_config_global WHERE"
                                                    + " id=1"),
                                    "mantenimiento")
                            == 1)
                        throw new FalloApi(
                                503,
                                "MANTENIMIENTO",
                                "El sistema está en mantenimiento. Intenta más tarde.");
                    var permisos =
                            SqlBackend.fila(
                                    con,
                                    "SELECT * FROM tbl_roles_permisos WHERE rol=?",
                                    identidad.rol());
                    String accion =
                            Set.of("GET", "HEAD").contains(metodo)
                                    ? "leer"
                                    : "DELETE".equals(metodo) ? "eliminar" : "editar";
                    if (permisos == null || SqlBackend.numero(permisos, accion) != 1)
                        throw new FalloApi(
                                403, "PERMISO_REQUERIDO", "Tu rol no permite esta operación");
                    return null;
                });
    }
}
