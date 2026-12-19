package com.sotransco.telemetria.administracion.web;

import com.sotransco.telemetria.acceso.aplicacion.SesionesAcceso;
import com.sotransco.telemetria.acceso.web.FiltroAcceso;
import com.sotransco.telemetria.administracion.aplicacion.AdministracionBackend;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
public class AdministracionController {
    private final AdministracionBackend admin;

    public AdministracionController(AdministracionBackend admin) {
        this.admin = admin;
    }

    private String actor(HttpServletRequest r) {
        return ((SesionesAcceso.Identidad) r.getAttribute(FiltroAcceso.IDENTIDAD)).username();
    }

    @GetMapping("/api/configuracion-publica")
    public Map<String, Object> publica() {
        return admin.global();
    }

    @GetMapping("/api/settings/global")
    public Map<String, Object> global() {
        return admin.global();
    }

    @PutMapping("/api/settings/global")
    public Map<String, Object> guardarGlobal(
            @RequestBody AdministracionBackend.Global c, HttpServletRequest r) {
        return admin.guardarGlobal(c, actor(r));
    }

    @GetMapping("/api/settings/usuarios")
    public List<Map<String, Object>> usuarios() {
        return admin.usuarios();
    }

    @PostMapping("/api/settings/usuarios")
    public Map<String, Object> crear(
            @RequestBody AdministracionBackend.Cuenta c, HttpServletRequest r) {
        return admin.guardarUsuario(null, c, actor(r));
    }

    @PutMapping("/api/settings/usuarios/{id}")
    public Map<String, Object> editar(
            @PathVariable Long id,
            @RequestBody AdministracionBackend.Cuenta c,
            HttpServletRequest r) {
        return admin.guardarUsuario(id, c, actor(r));
    }

    @GetMapping("/api/settings/roles")
    public List<Map<String, Object>> roles() {
        return admin.roles();
    }

    @PutMapping("/api/settings/roles/{rol}")
    public Map<String, Object> permisos(
            @PathVariable String rol,
            @RequestBody AdministracionBackend.Permisos c,
            HttpServletRequest r) {
        return admin.guardarRol(rol, c, actor(r));
    }
}
