package com.sotransco.telemetria.rfid.web;

import com.sotransco.telemetria.rfid.aplicacion.Lectura;
import com.sotransco.telemetria.rfid.aplicacion.RfidBackend;
import com.sotransco.telemetria.web.FalloApi;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

@RestController
@RequestMapping("/api/rfid")
public class RfidController {
    private final RfidBackend rfid;
    private final String clavePruebas, claveReal;
    private final boolean realHabilitado;

    public RfidController(
            RfidBackend rfid,
            @Value("${telemetria.rfid.clave-pruebas:}") String prueba,
            @Value("${telemetria.rfid.clave-real:}") String real,
            @Value("${telemetria.rfid.real-habilitado:false}") boolean habilitado) {
        if ((!prueba.isBlank() && prueba.length() < 32) || (!real.isBlank() && real.length() < 32))
            throw new IllegalArgumentException(
                    "Las claves de integración requieren al menos 32 caracteres");
        if (!prueba.isBlank() && prueba.equals(real))
            throw new IllegalArgumentException("Las claves de pruebas y real deben ser distintas");
        this.rfid = rfid;
        this.clavePruebas = prueba;
        this.claveReal = real;
        this.realHabilitado = habilitado;
    }

    private void autenticar(String clave, String esperada) {
        if (esperada.isBlank())
            throw new FalloApi(
                    503, "RECEPTOR_NO_CONFIGURADO", "Este receptor aún no está habilitado");
        if (clave == null
                || !MessageDigest.isEqual(
                        clave.getBytes(StandardCharsets.UTF_8),
                        esperada.getBytes(StandardCharsets.UTF_8)))
            throw new FalloApi(401, "CLAVE_DISPOSITIVO_INVALIDA", "Clave de integración inválida");
    }

    @PostMapping("/pruebas")
    public Map<String, Object> pruebas(
            @RequestHeader(value = "X-RFID-Key", required = false) String clave,
            @RequestBody Lectura p) {
        autenticar(clave, clavePruebas);
        return rfid.recibir("PRUEBA", p);
    }

    @PostMapping("/lecturas")
    public Map<String, Object> real(
            @RequestHeader(value = "X-RFID-Key", required = false) String clave,
            @RequestBody Lectura p) {
        if (!realHabilitado)
            throw new FalloApi(
                    503,
                    "RECEPCION_REAL_DESHABILITADA",
                    "La recepción real todavía está deshabilitada");
        autenticar(clave, claveReal);
        return rfid.recibir("REAL", p);
    }
}
