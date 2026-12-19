package com.sotransco.telemetria.rfid.web;

import com.sotransco.telemetria.monitoreo.sqlite.PanelTelemetriaDAO;
import com.sotransco.telemetria.rfid.aplicacion.ConsultasRfid;

import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
public class ObservacionesController {
    private final ConsultasRfid rfid;

    public ObservacionesController(ConsultasRfid rfid) {
        this.rfid = rfid;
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
}
