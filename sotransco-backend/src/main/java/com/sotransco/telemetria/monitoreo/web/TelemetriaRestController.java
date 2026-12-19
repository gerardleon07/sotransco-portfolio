package com.sotransco.telemetria.monitoreo.web;

import com.sotransco.telemetria.monitoreo.sqlite.PanelTelemetriaDAO;
import com.sotransco.telemetria.monitoreo.sqlite.TelemetriaDAO;
import com.sotransco.telemetria.rfid.aplicacion.ConsultasRfid;
import com.sotransco.telemetria.simulacion.aplicacion.SesionSimulacion;
import com.sotransco.telemetria.web.FalloApi;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.concurrent.*;

@RestController
@RequestMapping("/api/telemetria")
public class TelemetriaRestController {
    private final TelemetriaDAO dao;
    private final PanelTelemetriaDAO legado;
    private final ConsultasRfid rfid;
    private final SesionSimulacion sesion;
    private final ExecutorService executor;

    public TelemetriaRestController(
            TelemetriaDAO dao,
            PanelTelemetriaDAO legado,
            ConsultasRfid rfid,
            SesionSimulacion sesion,
            ExecutorService executor) {
        this.dao = dao;
        this.legado = legado;
        this.rfid = rfid;
        this.sesion = sesion;
        this.executor = executor;
    }

    public record CatalogosDTO(
            List<TelemetriaDAO.AutobusCatalogo> autobuses,
            List<TelemetriaDAO.AndenCatalogo> andenes) {}

    @GetMapping("/catalogos")
    public CompletableFuture<ResponseEntity<CatalogosDTO>> catalogos() {
        return CompletableFuture.supplyAsync(
                () ->
                        ResponseEntity.ok()
                                .header("Cache-Control", "no-store")
                                .body(new CatalogosDTO(dao.listarAutobuses(), dao.listarAndenes())),
                executor);
    }

    @GetMapping("/estado")
    public CompletableFuture<PanelTelemetriaDAO.Panel> estado() {
        return CompletableFuture.supplyAsync(() -> rfid.panel("REAL", "REAL"), executor);
    }

    @GetMapping("/legado")
    public CompletableFuture<PanelTelemetriaDAO.Panel> legado() {
        return CompletableFuture.supplyAsync(
                () -> legado.leer(null, 0, 60, "ASIGNACION_ANDEN", "DESPACHO", null), executor);
    }

    @PostMapping("/registro")
    public void registroAnterior() {
        throw new FalloApi(
                410,
                "ENTRADA_LEGADA_RETIRADA",
                "Usa /api/rfid/pruebas o /api/rfid/lecturas con observaciones tipificadas");
    }

    @GetMapping("/simulacion/estado")
    public CompletableFuture<PanelTelemetriaDAO.Panel> simulado() {
        return sesion.panel();
    }
}
