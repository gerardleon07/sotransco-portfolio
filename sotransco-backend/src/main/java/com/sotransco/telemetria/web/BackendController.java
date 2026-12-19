package com.sotransco.telemetria.web;

import com.sotransco.telemetria.acceso.aplicacion.SesionesAcceso;
import com.sotransco.telemetria.acceso.web.FiltroAcceso;
import com.sotransco.telemetria.administracion.sqlite.SettingsDAO;
import com.sotransco.telemetria.metricas.aplicacion.MetricasBackend;
import com.sotransco.telemetria.rfid.aplicacion.RfidBackend;
import com.sotransco.telemetria.rfid.serial.RfidSerialGateway;
import com.sotransco.telemetria.simulacion.aplicacion.SesionSimulacion;
import com.sotransco.telemetria.monitoreo.sqlite.PanelTelemetriaDAO;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.concurrent.CompletableFuture;

@RestController
public class BackendController {
    private final SettingsDAO settings;
    private final SesionSimulacion sesion;
    private final RfidBackend rfid;
    private final MetricasBackend metricas;
    private final java.util.concurrent.ExecutorService executor;
    private final RfidSerialGateway serial;

    public BackendController(
            SettingsDAO settings,
            SesionSimulacion sesion,
            RfidBackend rfid,
            MetricasBackend metricas,
            java.util.concurrent.ExecutorService executor,
            RfidSerialGateway serial) {
        this.settings = settings;
        this.sesion = sesion;
        this.rfid = rfid;
        this.metricas = metricas;
        this.executor = executor;
        this.serial = serial;
    }

    private String actor(HttpServletRequest req) {
        return ((SesionesAcceso.Identidad) req.getAttribute(FiltroAcceso.IDENTIDAD)).username();
    }

    @GetMapping("/api/salud")
    public Map<String, Object> salud() {
        return Map.of("estado", "DISPONIBLE", "versionContrato", 1);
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

    @GetMapping("/api/observaciones/pruebas")
    public List<Map<String, Object>> pruebas(@RequestParam String canal) {
        return rfid.lecturas("PRUEBA", canal);
    }

    @GetMapping("/api/observaciones/real/pagina")
    public Map<String, Object> paginaReal(
            @RequestParam(defaultValue = "9223372036854775807") long antes,
            @RequestParam(defaultValue = "50") int limite) {
        return rfid.pagina("REAL", "REAL", antes, limite);
    }

    @GetMapping("/api/observaciones/real")
    public List<Map<String, Object>> real() {
        return rfid.lecturas("REAL", "REAL");
    }

    @GetMapping("/api/observaciones/pruebas/panel")
    public PanelTelemetriaDAO.Panel panel(@RequestParam String canal) {
        return rfid.panel("PRUEBA", canal);
    }

    @GetMapping("/api/metricas/simulacion")
    public CompletableFuture<Map<String, Object>> simulacion(
            @RequestParam String sesionId, @RequestParam double desde, @RequestParam double hasta) {
        return sesion.estado()
                .thenApplyAsync(
                        estado -> {
                            if (sesionId.equals(estado.get("sesionId"))
                                    && hasta > ((Number) estado.get("tiempoActual")).doubleValue())
                                throw FalloApi.invalido(
                                        "hasta no puede superar el reloj de la sesión actual");
                            return metricas.simulacion(sesionId, desde, hasta);
                        },
                        executor);
    }

    @GetMapping("/api/metricas/real")
    public Map<String, Object> metricasReal(
            @RequestParam String desde, @RequestParam String hasta) {
        return metricas.observado("REAL", "REAL", desde, hasta);
    }

    @GetMapping("/api/metricas/pruebas")
    public Map<String, Object> metricasPrueba(
            @RequestParam String canal, @RequestParam String desde, @RequestParam String hasta) {
        return metricas.observado("PRUEBA", canal, desde, hasta);
    }

    @GetMapping("/api/contrato")
    public Map<String, Object> contrato() {
        return Map.of(
                "versionContrato",
                1,
                "autenticacion",
                "Authorization: Bearer <accessToken>; Settings solo ROLE_ADMIN",
                "integracion",
                "X-RFID-Key; claves distintas para /rfid/pruebas y /rfid/lecturas; real"
                        + " deshabilitado por defecto",
                "lecturas",
                "UID/lector no implican entrada ni salida: DETECCION solo se conserva; las"
                        + " transiciones requieren tipo explícito; el intercambio exterior usa"
                        + " INICIO_INTERCAMBIO_EXTERIOR y FIN_INTERCAMBIO_EXTERIOR",
                "separacion",
                List.of("SIMULACION con sesionId", "PRUEBA remota con canal", "REAL"),
                "tasas",
                Map.of(
                        "lambda",
                        "llegadas/minuto",
                        "muServicio",
                        "1/media de permanencias completas en posición",
                        "tasaSalidas",
                        "salidas/minuto",
                        "tasaMuLegada",
                        "campo tasaMu de los paneles anteriores equivale a tasaSalidas, no a"
                                + " muServicio"),
                "settings",
                "IDs internos estables; PUT requiere version; desactivación con activo=false; no"
                        + " borrado físico",
                "errores",
                List.of(
                        "400 validación",
                        "401 autenticación",
                        "403 permisos",
                        "404 inexistente",
                        "409 conflicto/versión",
                        "503 no disponible"));
    }
}
