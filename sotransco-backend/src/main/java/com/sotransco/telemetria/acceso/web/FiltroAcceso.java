package com.sotransco.telemetria.acceso.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sotransco.telemetria.acceso.aplicacion.SesionesAcceso;
import com.sotransco.telemetria.administracion.aplicacion.AdministracionBackend;
import com.sotransco.telemetria.web.FalloApi;

import jakarta.servlet.*;
import jakarta.servlet.http.*;

import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;
import java.util.Map;

@Component
@Order(10)
public class FiltroAcceso extends OncePerRequestFilter {
    public static final String IDENTIDAD = "sotransco.identidad";
    private final SesionesAcceso sesiones;
    private final ObjectMapper json;
    private final AdministracionBackend admin;

    public FiltroAcceso(SesionesAcceso sesiones, ObjectMapper json, AdministracionBackend admin) {
        this.sesiones = sesiones;
        this.json = json;
        this.admin = admin;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String ruta = req.getServletPath();
        if (!ruta.startsWith("/api/")
                || req.getMethod().equals("OPTIONS")
                || ruta.equals("/api/auth/login")
                || ruta.equals("/api/salud")
                || ruta.equals("/api/configuracion-publica")
                || ruta.startsWith("/api/rfid/")) {
            chain.doFilter(req, res);
            return;
        }
        try {
            var identidad = sesiones.validar(req.getHeader("Authorization"));
            admin.autorizar(identidad, req.getMethod(), ruta);
            req.setAttribute(IDENTIDAD, identidad);
        } catch (FalloApi ex) {
            escribir(req, res, ex.estado(), ex.codigo(), ex.getMessage());
            return;
        } catch (RuntimeException ex) {
            System.getLogger(getClass().getName())
                    .log(System.Logger.Level.ERROR, "No se pudo validar una sesión", ex);
            escribir(req, res, 503, "AUTENTICACION_NO_DISPONIBLE", "No se pudo validar la sesión");
            return;
        }
        chain.doFilter(req, res);
    }

    private void escribir(
            HttpServletRequest req,
            HttpServletResponse res,
            int estado,
            String codigo,
            String mensaje)
            throws IOException {
        res.setStatus(estado);
        res.setContentType("application/json");
        res.setCharacterEncoding("UTF-8");
        json.writeValue(
                res.getWriter(),
                Map.of(
                        "codigo",
                        codigo,
                        "mensaje",
                        mensaje,
                        "timestamp",
                        Instant.now().toString(),
                        "ruta",
                        req.getServletPath(),
                        "camposInvalidos",
                        Map.of()));
    }
}
