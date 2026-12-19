package com.sotransco.telemetria.web;



import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
public class BackendController {
    @GetMapping("/api/salud")
    public Map<String, Object> salud() {
        return Map.of("estado", "DISPONIBLE", "versionContrato", 1);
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
