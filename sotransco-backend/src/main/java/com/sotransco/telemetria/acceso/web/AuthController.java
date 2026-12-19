package com.sotransco.telemetria.acceso.web;

import com.sotransco.telemetria.acceso.aplicacion.SesionesAcceso;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    public record Credenciales(String username, String password) {
        @Override
        public String toString() {
            return "Credenciales[protegidas]";
        }
    }

    private final SesionesAcceso sesiones;

    public AuthController(SesionesAcceso sesiones) {
        this.sesiones = sesiones;
    }

    @PostMapping("/login")
    public org.springframework.http.ResponseEntity<SesionesAcceso.Login> login(
            @RequestBody Credenciales c) {
        return org.springframework.http.ResponseEntity.ok()
                .cacheControl(org.springframework.http.CacheControl.noStore())
                .body(sesiones.login(c.username(), c.password()));
    }

    @PostMapping("/logout")
    public Map<String, String> logout(@RequestHeader("Authorization") String token) {
        sesiones.logout(token);
        return Map.of("mensaje", "Sesión cerrada");
    }

    @GetMapping("/me")
    public SesionesAcceso.Identidad me(HttpServletRequest req) {
        return (SesionesAcceso.Identidad) req.getAttribute(FiltroAcceso.IDENTIDAD);
    }
}
