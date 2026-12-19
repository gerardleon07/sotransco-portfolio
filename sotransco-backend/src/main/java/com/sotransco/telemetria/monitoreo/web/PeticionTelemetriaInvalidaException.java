package com.sotransco.telemetria.monitoreo.web;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

@ResponseStatus(HttpStatus.BAD_REQUEST)
public class PeticionTelemetriaInvalidaException extends RuntimeException {
    public PeticionTelemetriaInvalidaException(String message) {
        super(message);
    }
}
