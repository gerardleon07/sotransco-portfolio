package com.sotransco.telemetria.administracion.aplicacion;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sotransco.telemetria.acceso.aplicacion.SesionesAcceso;
import com.sotransco.telemetria.acceso.sqlite.UsuarioDAO;
import com.sotransco.telemetria.acceso.web.FiltroAcceso;
import com.sotransco.telemetria.infraestructura.sqlite.SqlBackend;
import com.sotransco.telemetria.web.FalloApi;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.nio.file.Path;
import java.util.Map;

class AdministracionBackendTest {
    @TempDir Path temp;
    AdministracionBackend admin;
    SesionesAcceso sesiones;
    String previous;
    final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(4);
    final String password = "Prueba-local-2026";

    @BeforeEach
    void setup() {
        previous = System.getProperty("sotransco.sqlite.url");
        System.setProperty("sotransco.sqlite.url", "jdbc:sqlite:" + temp.resolve("admin.db"));
        SqlBackend.tx(
                con -> {
                    SqlBackend.actualizar(
                            con,
                            "CREATE TABLE usuarios(id INTEGER PRIMARY KEY,username TEXT UNIQUE NOT"
                                + " NULL,password_hash TEXT NOT NULL,nombre TEXT,rol TEXT,entidadId"
                                + " INTEGER)");
                    SqlBackend.actualizar(
                            con,
                            "CREATE TABLE tbl_sesiones_acceso(token_hash TEXT PRIMARY KEY,username"
                                    + " TEXT,expira_ms INTEGER)");
                    SqlBackend.actualizar(
                            con,
                            "CREATE TABLE tbl_auditoria_settings(id INTEGER PRIMARY KEY,instante"
                                + " TEXT,actor TEXT,entidad TEXT,id_interno TEXT,antes TEXT,despues"
                                + " TEXT)");
                    return null;
                });
        admin = new AdministracionBackend(null, encoder, new ObjectMapper());
        sesiones = new SesionesAcceso(null, admin, new UsuarioDAO(), encoder, 480);
        admin.guardarUsuario(
                null,
                new AdministracionBackend.Cuenta(
                        "admin", "Administrador", "ROLE_ADMIN", true, password, null),
                "bootstrap");
    }

    @AfterEach
    void cleanup() {
        if (previous == null) System.clearProperty("sotransco.sqlite.url");
        else System.setProperty("sotransco.sqlite.url", previous);
    }

    Map<String, Object> cliente() {
        return admin.guardarUsuario(
                null,
                new AdministracionBackend.Cuenta(
                        "cliente", "Cliente", "ROLE_DUENO", true, password, null),
                "admin");
    }

    long id(Map<String, Object> r) {
        return ((Number) r.get("id")).longValue();
    }

    @Test
    void suspensionRevocaSesionesYLoginSinExponerCredenciales() {
        assertFalse(
                new AdministracionBackend.Cuenta(
                                "cliente", "Cliente", "ROLE_DUENO", true, password, null)
                        .toString()
                        .contains(password));
        var cuenta = cliente();
        var login = sesiones.login("cliente", password);
        assertEquals("cliente", sesiones.validar("Bearer " + login.accessToken()).username());
        admin.guardarUsuario(
                id(cuenta),
                new AdministracionBackend.Cuenta("cliente", "Cliente", "ROLE_DUENO", false, "", 0L),
                "admin");
        assertEquals(
                401,
                assertThrows(
                                FalloApi.class,
                                () -> sesiones.validar("Bearer " + login.accessToken()))
                        .estado());
        assertEquals(
                401,
                assertThrows(FalloApi.class, () -> sesiones.login("cliente", password)).estado());
        assertFalse(admin.usuarios().toString().contains("password"));
        var audit =
                SqlBackend.tx(con -> SqlBackend.filas(con, "SELECT * FROM tbl_auditoria_settings"));
        assertFalse(audit.toString().contains(password));
        assertFalse(audit.toString().contains("password_hash"));
        var hash =
                SqlBackend.tx(
                        con ->
                                SqlBackend.fila(
                                        con,
                                        "SELECT password_hash FROM usuarios WHERE"
                                                + " username='cliente'"));
        assertTrue(encoder.matches(password, hash.get("password_hash").toString()));
    }

    @Test
    void evitaPerderAdministradorYVersionesObsoletas() {
        var cuenta = admin.usuarios().getFirst();
        assertThrows(
                FalloApi.class,
                () ->
                        admin.guardarUsuario(
                                id(cuenta),
                                new AdministracionBackend.Cuenta(
                                        "admin", "Admin", "ROLE_ADMIN", false, "", 0L),
                                "admin"));
        assertThrows(
                FalloApi.class,
                () ->
                        admin.guardarUsuario(
                                id(cuenta),
                                new AdministracionBackend.Cuenta(
                                        "admin", "Admin", "ROLE_DUENO", true, "", 0L),
                                "otro"));
        var c = cliente();
        admin.guardarUsuario(
                id(c),
                new AdministracionBackend.Cuenta("cliente", "Nuevo", "ROLE_DUENO", true, "", 0L),
                "admin");
        assertEquals(
                409,
                assertThrows(
                                FalloApi.class,
                                () ->
                                        admin.guardarUsuario(
                                                id(c),
                                                new AdministracionBackend.Cuenta(
                                                        "cliente",
                                                        "Viejo",
                                                        "ROLE_DUENO",
                                                        true,
                                                        "",
                                                        0L),
                                                "admin"))
                        .estado());
    }

    @Test
    void permisosSeAplicanAlFiltroIncluyendoSesionesExistentes() throws Exception {
        cliente();
        String token = sesiones.login("cliente", password).accessToken();
        admin.guardarRol(
                "ROLE_DUENO", new AdministracionBackend.Permisos(true, false, false, 0L), "admin");
        var filter = new FiltroAcceso(sesiones, new ObjectMapper(), admin);
        for (String method : new String[] {"POST", "PUT", "DELETE"}) {
            var request = new MockHttpServletRequest(method, "/api/simulacion/comando");
            request.setServletPath("/api/simulacion/comando");
            request.addHeader("Authorization", "Bearer " + token);
            var response = new MockHttpServletResponse();
            filter.doFilter(request, response, new MockFilterChain());
            assertEquals(403, response.getStatus());
        }
        assertDoesNotThrow(
                () ->
                        admin.autorizar(
                                new SesionesAcceso.Identidad("cliente", "Cliente", "ROLE_DUENO"),
                                "GET",
                                "/api/telemetria/estado"));
        assertThrows(
                FalloApi.class,
                () ->
                        admin.autorizar(
                                new SesionesAcceso.Identidad("cliente", "Cliente", "ROLE_DUENO"),
                                "GET",
                                "/api/settings/usuarios"));
        assertThrows(
                FalloApi.class,
                () ->
                        admin.guardarRol(
                                "ROLE_ADMIN",
                                new AdministracionBackend.Permisos(false, false, false, 0L),
                                "admin"));
    }

    @Test
    void mantenimientoPersisteYPermiteRecuperacionAdministrativa() {
        cliente();
        admin.guardarGlobal(
                new AdministracionBackend.Global("Terminal", "", "UTC", "en-US", true, 0L),
                "admin");
        var reiniciado = new AdministracionBackend(null, encoder, new ObjectMapper());
        assertEquals("Terminal", reiniciado.global().get("nombre"));
        assertEquals(
                503,
                assertThrows(FalloApi.class, () -> sesiones.login("cliente", password)).estado());
        assertNotNull(sesiones.login("admin", password).accessToken());
        assertThrows(
                FalloApi.class,
                () ->
                        admin.autorizar(
                                new SesionesAcceso.Identidad("cliente", "Cliente", "ROLE_DUENO"),
                                "GET",
                                "/api/telemetria/estado"));
        admin.guardarGlobal(
                new AdministracionBackend.Global("Terminal", "", "UTC", "en-US", false, 1L),
                "admin");
        assertNotNull(sesiones.login("cliente", password).accessToken());
    }

    @Test
    void rechazaValoresInvalidosYNoSobrescribeLaConfiguracion() {
        assertThrows(
                FalloApi.class,
                () ->
                        admin.guardarGlobal(
                                new AdministracionBackend.Global(
                                        "App", "javascript:alert(1)", "UTC", "es-SV", false, 0L),
                                "admin"));
        assertThrows(
                FalloApi.class,
                () ->
                        admin.guardarGlobal(
                                new AdministracionBackend.Global(
                                        "App", "", "Zona/invalida", "es-SV", false, 0L),
                                "admin"));
        assertEquals("SOTRANSCO", admin.global().get("nombre"));
        assertEquals(
                409,
                assertThrows(
                                FalloApi.class,
                                () ->
                                        admin.guardarGlobal(
                                                new AdministracionBackend.Global(
                                                        "App", "", "UTC", "es-SV", false, 10L),
                                                "admin"))
                        .estado());
    }

    @Test
    void cambioDePasswordInvalidaTokenYConservaUsuario() {
        var c = cliente();
        String token = sesiones.login("cliente", password).accessToken();
        admin.guardarUsuario(
                id(c),
                new AdministracionBackend.Cuenta(
                        "cliente", "Cliente", "ROLE_DUENO", true, "Otra-prueba-2026", 0L),
                "admin");
        assertThrows(FalloApi.class, () -> sesiones.validar("Bearer " + token));
        assertThrows(FalloApi.class, () -> sesiones.login("cliente", password));
        assertNotNull(sesiones.login("cliente", "Otra-prueba-2026"));
    }
}
