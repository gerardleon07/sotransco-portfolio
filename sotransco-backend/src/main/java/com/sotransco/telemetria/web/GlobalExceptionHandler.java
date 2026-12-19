package com.sotransco.telemetria.web;

import com.sotransco.telemetria.monitoreo.web.PeticionTelemetriaInvalidaException;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.CompletionException;

@RestControllerAdvice
public class GlobalExceptionHandler {
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> error(Exception error, HttpServletRequest req) {
        Throwable causa = error;
        while ((causa instanceof CompletionException
                        || causa instanceof java.util.concurrent.ExecutionException)
                && causa.getCause() != null) causa = causa.getCause();
        int estado = 500;
        String codigo = "ERROR_INTERNO", mensaje = "No se pudo completar la operación";
        Map<String, String> campos = new LinkedHashMap<>();
        if (causa instanceof FalloApi fallo) {
            estado = fallo.estado();
            codigo = fallo.codigo();
            mensaje = fallo.getMessage();
        } else if (causa instanceof MethodArgumentNotValidException validacion) {
            estado = 400;
            codigo = "VALIDACION";
            mensaje = "Revisa los campos enviados";
            validacion
                    .getBindingResult()
                    .getFieldErrors()
                    .forEach(f -> campos.put(f.getField(), f.getDefaultMessage()));
        } else if (causa instanceof HttpMessageNotReadableException
                || causa instanceof MethodArgumentTypeMismatchException) {
            estado = 400;
            codigo = "FORMATO_INVALIDO";
            mensaje = "Formato de solicitud inválido";
        } else if (causa instanceof IllegalArgumentException
                || causa instanceof PeticionTelemetriaInvalidaException) {
            estado = 400;
            codigo = "PETICION_INVALIDA";
            mensaje = causa.getMessage();
        } else if (causa instanceof org.springframework.web.ErrorResponse respuestaWeb) {
            estado = respuestaWeb.getStatusCode().value();
            codigo = "HTTP_" + estado;
            mensaje = "Solicitud no admitida por este endpoint";
        } else if (causa instanceof IllegalStateException) {
            estado = 503;
            codigo = "SERVICIO_NO_DISPONIBLE";
        }
        if (estado >= 500)
            System.getLogger(getClass().getName())
                    .log(System.Logger.Level.ERROR, "Falló " + req.getServletPath(), error);
        Map<String, Object> cuerpo = new LinkedHashMap<>();
        cuerpo.put("codigo", codigo);
        cuerpo.put("mensaje", mensaje);
        cuerpo.put("camposInvalidos", campos);
        cuerpo.put("timestamp", Instant.now().toString());
        cuerpo.put("ruta", req.getServletPath());
        return ResponseEntity.status(estado).body(cuerpo);
    }
}
