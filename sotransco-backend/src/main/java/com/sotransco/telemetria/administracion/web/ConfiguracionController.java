package com.sotransco.telemetria.administracion.web;

import com.sotransco.telemetria.acceso.aplicacion.SesionesAcceso;
import com.sotransco.telemetria.acceso.web.FiltroAcceso;
import com.sotransco.telemetria.administracion.sqlite.SettingsDAO;
import com.sotransco.telemetria.rfid.serial.RfidSerialGateway;
import com.sotransco.telemetria.simulacion.aplicacion.SesionSimulacion;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.concurrent.CompletableFuture;

@RestController
public class ConfiguracionController {
    private final SettingsDAO settings;
    private final SesionSimulacion sesion;
    private final RfidSerialGateway serial;

    public ConfiguracionController(
            SettingsDAO settings, SesionSimulacion sesion, RfidSerialGateway serial) {
        this.settings = settings;
        this.sesion = sesion;
        this.serial = serial;
    }

    private String actor(HttpServletRequest req) {
        return ((SesionesAcceso.Identidad) req.getAttribute(FiltroAcceso.IDENTIDAD)).username();
    }

    @GetMapping("/api/settings")
    public Map<String, Object> settings() {
        return settings.listar();
    }

    @GetMapping("/api/settings/auditoria")
    public List<Map<String, Object>> auditoria() {
        return settings.auditoria();
    }

    @GetMapping("/api/settings/gateway-serial")
    public Map<String, Object> gatewaySerial() {
        return serial.estado();
    }

    @PostMapping("/api/settings/conductores")
    public CompletableFuture<Map<String, Object>> crearConductor(
            @RequestBody SettingsDAO.ConductorCambio c, HttpServletRequest r) {
        return sesion.editarSettings(() -> settings.conductor(null, c, actor(r)));
    }

    @PutMapping("/api/settings/conductores/{id}")
    public CompletableFuture<Map<String, Object>> editarConductor(
            @PathVariable String id,
            @RequestBody SettingsDAO.ConductorCambio c,
            HttpServletRequest r) {
        return sesion.editarSettings(() -> settings.conductor(id, c, actor(r)));
    }

    @PostMapping("/api/settings/conductores/asignaciones")
    public CompletableFuture<Map<String, Object>> asignarConductor(
            @RequestBody SettingsDAO.AsignacionConductor c, HttpServletRequest r) {
        return sesion.editarSettings(() -> settings.asignarConductor(c, actor(r)));
    }

    @DeleteMapping("/api/settings/conductores/{conductorId}/asignaciones/{autobusId}")
    public CompletableFuture<Map<String, Object>> desasignarConductor(
            @PathVariable String conductorId,
            @PathVariable String autobusId,
            HttpServletRequest r) {
        return sesion.editarSettings(
                () -> settings.desasignarConductor(conductorId, autobusId, actor(r)));
    }

    @PostMapping("/api/settings/autobuses")
    public CompletableFuture<Map<String, Object>> crearBus(
            @RequestBody SettingsDAO.BusCambio c, HttpServletRequest r) {
        String actor = actor(r);
        return sesion.editarSettings(() -> settings.bus(null, c, actor));
    }

    @PutMapping("/api/settings/autobuses/{id}")
    public CompletableFuture<Map<String, Object>> editarBus(
            @PathVariable String id, @RequestBody SettingsDAO.BusCambio c, HttpServletRequest r) {
        String actor = actor(r);
        return sesion.editarSettings(() -> settings.bus(id, c, actor));
    }

    @PostMapping("/api/settings/lectores")
    public CompletableFuture<Map<String, Object>> crearLector(
            @RequestBody SettingsDAO.LectorCambio c, HttpServletRequest r) {
        String actor = actor(r);
        return sesion.editarSettings(() -> settings.lector(null, c, actor));
    }

    @PutMapping("/api/settings/lectores/{id}")
    public CompletableFuture<Map<String, Object>> editarLector(
            @PathVariable String id,
            @RequestBody SettingsDAO.LectorCambio c,
            HttpServletRequest r) {
        String actor = actor(r);
        return sesion.editarSettings(() -> settings.lector(id, c, actor));
    }

    @PostMapping("/api/settings/andenes")
    public CompletableFuture<Map<String, Object>> crearAnden(
            @RequestBody SettingsDAO.AndenCambio c, HttpServletRequest r) {
        String actor = actor(r);
        return sesion.editarSettings(() -> settings.anden(null, c, actor));
    }

    @PutMapping("/api/settings/andenes/{id}")
    public CompletableFuture<Map<String, Object>> editarAnden(
            @PathVariable String id, @RequestBody SettingsDAO.AndenCambio c, HttpServletRequest r) {
        String actor = actor(r);
        return sesion.editarSettings(() -> settings.anden(id, c, actor));
    }

    @PutMapping("/api/settings/parametros")
    public CompletableFuture<Map<String, Object>> parametros(
            @RequestBody SettingsDAO.ParametrosCambio c, HttpServletRequest r) {
        String actor = actor(r);
        return sesion.editarSettings(() -> settings.parametros(c, actor));
    }
}
