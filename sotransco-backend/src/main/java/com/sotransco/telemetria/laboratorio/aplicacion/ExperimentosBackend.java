package com.sotransco.telemetria.laboratorio.aplicacion;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sotransco.telemetria.infraestructura.sqlite.SqlBackend;
import com.sotransco.telemetria.web.FalloApi;

import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.*;

@Service
public class ExperimentosBackend {
    public record Registro(
            String id,
            long creadoMs,
            String fecha,
            String ruta,
            String franja,
            Object casos,
            Object resultado) {}

    private final ObjectMapper json;

    public ExperimentosBackend(ObjectMapper json) {
        this.json = json;
    }

    public String guardar(
            String fecha, String ruta, String franja, Object casos, Object resultado) {
        String id = UUID.randomUUID().toString();
        String casosJson = serializar(casos), resultadoJson = serializar(resultado);
        SqlBackend.escritura(
                con -> {
                    SqlBackend.actualizar(
                            con,
                            """
                            INSERT INTO tbl_experimentos_historicos
                            (id,creado_ms,fecha,ruta,franja,casos_json,resultado_json)
                            VALUES (?,?,?,?,?,?,?)
                            """,
                            id,
                            System.currentTimeMillis(),
                            fecha,
                            ruta,
                            franja,
                            casosJson,
                            resultadoJson);
                    return null;
                });
        return id;
    }

    public List<Map<String, Object>> listar() {
        return SqlBackend.tx(
                con ->
                        SqlBackend.filas(
                                con,
                                """
                                SELECT id,creado_ms,fecha,ruta,franja
                                FROM tbl_experimentos_historicos ORDER BY creado_ms DESC LIMIT 100
                                """));
    }

    public Map<String, Object> obtener(String id) {
        return SqlBackend.tx(
                con -> {
                    Map<String, Object> fila =
                            SqlBackend.fila(
                                    con,
                                    "SELECT * FROM tbl_experimentos_historicos WHERE id=?",
                                    id);
                    if (fila == null)
                        throw new FalloApi(
                                404,
                                "EXPERIMENTO_NO_ENCONTRADO",
                                "No existe el experimento solicitado");
                    Map<String, Object> respuesta = new LinkedHashMap<>();
                    respuesta.put("id", fila.get("id"));
                    respuesta.put("creadoMs", fila.get("creado_ms"));
                    respuesta.put(
                            "creado",
                            Instant.ofEpochMilli(((Number) fila.get("creado_ms")).longValue())
                                    .toString());
                    respuesta.put("fecha", fila.get("fecha"));
                    respuesta.put("ruta", fila.get("ruta"));
                    respuesta.put("franja", fila.get("franja"));
                    respuesta.put("casos", deserializar(fila.get("casos_json").toString()));
                    respuesta.put("resultado", deserializar(fila.get("resultado_json").toString()));
                    return respuesta;
                });
    }

    private String serializar(Object valor) {
        try {
            return json.writeValueAsString(valor);
        } catch (JsonProcessingException ex) {
            throw new FalloApi(
                    422,
                    "EXPERIMENTO_NO_SERIALIZABLE",
                    "No se pudo guardar el resultado del experimento");
        }
    }

    private Object deserializar(String valor) {
        try {
            return json.readValue(valor, Object.class);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Experimento almacenado con JSON inválido", ex);
        }
    }
}
