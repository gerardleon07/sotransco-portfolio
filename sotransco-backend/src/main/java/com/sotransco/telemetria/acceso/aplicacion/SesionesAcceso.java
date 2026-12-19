package com.sotransco.telemetria.acceso.aplicacion;

import com.sotransco.telemetria.administracion.aplicacion.AdministracionBackend;
import com.sotransco.telemetria.infraestructura.sqlite.EsquemaBackend;
import com.sotransco.telemetria.infraestructura.sqlite.SqlBackend;
import com.sotransco.telemetria.web.FalloApi;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.Instant;
import java.util.*;

@Service
public class SesionesAcceso {
    public record Identidad(String username, String nombre, String rol) {}

    public record Login(
            String username,
            String nombre,
            String rol,
            String accessToken,
            String tokenType,
            String expiresAt) {
        @Override
        public String toString() {
            return "Login[sesión protegida]";
        }
    }

    private final ConsultaUsuarios usuarios;
    private final PasswordEncoder encoder;
    private final long duracion;
    private final SecureRandom azar = new SecureRandom();

    public SesionesAcceso(
            EsquemaBackend esquema,
            AdministracionBackend administracion,
            ConsultaUsuarios usuarios,
            PasswordEncoder encoder,
            @Value("${telemetria.seguridad.sesion-minutos:480}") long minutos) {
        if (minutos < 1 || minutos > 10080)
            throw new IllegalArgumentException("Duración de sesión inválida");
        this.usuarios = usuarios;
        this.encoder = encoder;
        this.duracion = minutos * 60000;
    }

    public static String hash(String valor) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(valor.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    public Login login(String username, String password) {
        if (username == null
                || password == null
                || username.isBlank()
                || username.length() > 100
                || password.length() > 200) throw FalloApi.invalido("Credenciales inválidas");
        var usuario = usuarios.buscarPorUsername(username);
        if (usuario == null || !encoder.matches(password, usuario.getPasswordHash()))
            throw new FalloApi(401, "CREDENCIALES_INVALIDAS", "Credenciales incorrectas");
        if (!Set.of("ROLE_ADMIN", "ROLE_CONDUCTOR", "ROLE_DUENO").contains(usuario.getRol()))
            throw new FalloApi(403, "ROL_INVALIDO", "La cuenta no tiene un rol habilitado");
        byte[] bytes = new byte[32];
        azar.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        long expira = System.currentTimeMillis() + duracion;
        SqlBackend.escritura(
                con -> {
                    var vigente =
                            SqlBackend.fila(
                                    con,
                                    "SELECT activo,rol,password_hash FROM usuarios WHERE"
                                            + " username=?",
                                    username);
                    if (vigente == null
                            || SqlBackend.numero(vigente, "activo") != 1
                            || !Objects.equals(
                                    vigente.get("password_hash"), usuario.getPasswordHash())
                            || !Objects.equals(vigente.get("rol"), usuario.getRol()))
                        throw new FalloApi(
                                401,
                                "CREDENCIALES_INVALIDAS",
                                "Credenciales incorrectas o cuenta suspendida");
                    if (!"ROLE_ADMIN".equals(usuario.getRol())
                            && SqlBackend.numero(
                                            SqlBackend.fila(
                                                    con,
                                                    "SELECT mantenimiento FROM tbl_config_global"
                                                            + " WHERE id=1"),
                                            "mantenimiento")
                                    == 1)
                        throw new FalloApi(
                                503,
                                "MANTENIMIENTO",
                                "El sistema está en mantenimiento. Intenta más tarde.");
                    SqlBackend.actualizar(
                            con,
                            "DELETE FROM tbl_sesiones_acceso WHERE expira_ms<=?",
                            System.currentTimeMillis());
                    SqlBackend.actualizar(
                            con,
                            "INSERT INTO tbl_sesiones_acceso VALUES (?,?,?)",
                            hash(token),
                            usuario.getUsername(),
                            expira);
                    return null;
                });
        return new Login(
                usuario.getUsername(),
                Objects.toString(usuario.getNombre(), usuario.getUsername()),
                usuario.getRol(),
                token,
                "Bearer",
                Instant.ofEpochMilli(expira).toString());
    }

    public Identidad validar(String cabecera) {
        String token = token(cabecera);
        return SqlBackend.tx(
                con -> {
                    var fila =
                            SqlBackend.fila(
                                    con,
                                    """
SELECT u.username,u.nombre,u.rol FROM tbl_sesiones_acceso s JOIN usuarios u ON u.username=s.username
WHERE s.token_hash=? AND s.expira_ms>? AND u.activo=1
""",
                                    hash(token),
                                    System.currentTimeMillis());
                    if (fila == null)
                        throw new FalloApi(401, "SESION_INVALIDA", "Inicia sesión nuevamente");
                    return new Identidad(
                            fila.get("username").toString(),
                            Objects.toString(fila.get("nombre"), fila.get("username").toString()),
                            fila.get("rol").toString());
                });
    }

    private String token(String cabecera) {
        if (cabecera == null || !cabecera.startsWith("Bearer ") || cabecera.length() > 200)
            throw new FalloApi(401, "SESION_REQUERIDA", "Se requiere Authorization: Bearer");
        return cabecera.substring(7);
    }

    public void logout(String cabecera) {
        String token = token(cabecera);
        SqlBackend.tx(
                con -> {
                    SqlBackend.actualizar(
                            con, "DELETE FROM tbl_sesiones_acceso WHERE token_hash=?", hash(token));
                    return null;
                });
    }
}
