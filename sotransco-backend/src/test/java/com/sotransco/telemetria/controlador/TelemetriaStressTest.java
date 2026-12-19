package com.sotransco.telemetria.controlador;

import static org.junit.jupiter.api.Assertions.*;

import com.sotransco.telemetria.app.ApiApplication;
import com.sotransco.telemetria.backend.SqlBackend;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.*;

import java.nio.file.Files;
import java.time.Instant;
import java.util.*;

/** Contratos de integración. Base temporal propia; no utilizar la base de la aplicación. */
@SpringBootTest(
        classes = ApiApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "telemetria.rfid.clave-pruebas=CLAVE-EXCLUSIVA-PRUEBAS-AISLADAS-2026-0001",
            "telemetria.rfid.real-habilitado=false",
            "telemetria.simulacion.tick-ms=999999999"
        })
public class TelemetriaStressTest {
    private static final String PASSWORD = "Solo-Pruebas-Aisladas-2026";
    private static final String CLAVE = "CLAVE-EXCLUSIVA-PRUEBAS-AISLADAS-2026-0001";

    static {
        try {
            System.setProperty(
                    "sotransco.sqlite.url",
                    "jdbc:sqlite:"
                            + Files.createTempDirectory("sotransco-contrato-").resolve("datos.db"));
            System.setProperty("sotransco.admin.inicial.usuario", "admin-pruebas");
            System.setProperty("sotransco.admin.inicial.password", PASSWORD);
        } catch (Exception ex) {
            throw new ExceptionInInitializerError(ex);
        }
    }

    @org.springframework.test.context.DynamicPropertySource
    static void aislar(org.springframework.test.context.DynamicPropertyRegistry registry) {
        registry.add("telemetria.simulacion.automatica", () -> false);
    }

    @Autowired TestRestTemplate rest;
    @Autowired com.sotransco.telemetria.backend.DespachoBackend despacho;
    @Autowired com.sotransco.telemetria.backend.RfidBackend rfid;
    @Autowired com.sotransco.telemetria.backend.MetricasBackend metricasBackend;
    @Autowired com.sotransco.telemetria.backend.HistoricoBackend historicoBackend;
    @Autowired com.sotransco.telemetria.backend.LaboratorioAuditable laboratorioAuditable;

    @BeforeEach
    void datos() {
        SqlBackend.tx(
                con -> {
                    SqlBackend.actualizar(con, "DELETE FROM tbl_despacho");
                    SqlBackend.actualizar(con, "DELETE FROM tbl_estado_observado");
                    SqlBackend.actualizar(con, "DELETE FROM tbl_rfid_recibidas");
                    SqlBackend.actualizar(
                            con,
                            """
INSERT OR IGNORE INTO tbl_autobuses(id,id_interno,nombre_visible,placa,ramal,uid_tag,capacidad,estado,activo)
VALUES ('CONTRATO-G','interno-contrato-g','Unidad contrato','CONTRATO-G','RUTA_53G','UID-CONTRATO-G',50,'EN_CAMINO',1)
""");
                    SqlBackend.actualizar(
                            con,
                            """
INSERT OR IGNORE INTO usuarios(username,password_hash,nombre,rol)
SELECT 'conductor-pruebas',password_hash,'Conductor pruebas','ROLE_CONDUCTOR' FROM usuarios WHERE username='admin-pruebas'
""");
                    return null;
                });
    }

    private String token(String usuario) {
        var respuesta =
                rest.postForEntity(
                        "/api/auth/login",
                        Map.of("username", usuario, "password", PASSWORD),
                        Map.class);
        assertEquals(HttpStatus.OK, respuesta.getStatusCode());
        return respuesta.getBody().get("accessToken").toString();
    }

    private HttpHeaders acceso(String token) {
        HttpHeaders h = new HttpHeaders();
        h.setBearerAuth(token);
        h.setContentType(MediaType.APPLICATION_JSON);
        return h;
    }

    private Map<String, Object> evento(String id, String tipo, int lector, Instant instante) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("mensajeId", id);
        p.put("dispositivoId", "pc-contrato");
        p.put("canal", "canal-contrato");
        p.put("uidTag", "UID-CONTRATO-G");
        p.put("idLector", lector);
        p.put("instante", instante.toString());
        p.put("tipo", tipo);
        p.put("recorridoId", "recorrido-1");
        return p;
    }

    private ResponseEntity<Map> enviar(Map<String, Object> evento) {
        HttpHeaders h = new HttpHeaders();
        h.setContentType(MediaType.APPLICATION_JSON);
        h.set("X-RFID-Key", CLAVE);
        return rest.postForEntity("/api/rfid/pruebas", new HttpEntity<>(evento, h), Map.class);
    }

    @Test
    void rafagaConcurrenteConservaLecturasYDeduplicaReenvios() throws Exception {
        var inicio = new java.util.concurrent.CountDownLatch(1);
        var mensajes = new ArrayList<Map<String, Object>>();
        for (int i = 0; i < 32; i++)
            mensajes.add(evento("rafaga-" + i, "DETECCION", 1, Instant.now()));
        try (var executor = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            var resultados = new ArrayList<java.util.concurrent.Future<ResponseEntity<Map>>>();
            for (var mensaje : mensajes)
                resultados.add(
                        executor.submit(
                                () -> {
                                    inicio.await();
                                    return enviar(mensaje);
                                }));
            inicio.countDown();
            for (var resultado : resultados)
                assertTrue(
                        resultado
                                .get(20, java.util.concurrent.TimeUnit.SECONDS)
                                .getStatusCode()
                                .is2xxSuccessful());
        }
        assertEquals(Boolean.TRUE, enviar(mensajes.getFirst()).getBody().get("duplicado"));
        long total =
                SqlBackend.tx(
                        con ->
                                SqlBackend.numero(
                                        SqlBackend.fila(
                                                con,
                                                "SELECT COUNT(*) total FROM tbl_rfid_recibidas"
                                                    + " WHERE mensaje_id LIKE 'rafaga-%'"),
                                        "total"));
        assertEquals(32, total);
    }

    private void real(String id, String tipo, int lector, Instant instante) {
        assertEquals(
                true,
                rfid.recibir(
                                "REAL",
                                new com.sotransco.telemetria.backend.RfidBackend.Lectura(
                                        id,
                                        "dispositivo-real",
                                        null,
                                        "UID-CONTRATO-G",
                                        lector,
                                        instante.toString(),
                                        tipo,
                                        "recorrido-real",
                                        null))
                        .get("aplicada"));
    }

    private void prepararReasignacion() {
        Instant t = Instant.now().minusSeconds(10);
        real("real-llegada", "LLEGADA_SISTEMA", 2, t);
        real("real-entrada-b", "ENTRADA_POSICION", 2, t.plusSeconds(1));
        real("real-salida-b", "SALIDA_POSICION", 2, t.plusSeconds(2));
        real("real-entrada-a", "ENTRADA_POSICION", 1, t.plusSeconds(3));
    }

    @Test
    void despachoIdempotenteNoMueveLaObservacionYSeConfirmaPorRfid() {
        prepararReasignacion();
        var p =
                new com.sotransco.telemetria.backend.DespachoBackend.Orden(
                        "orden-1",
                        "CONTRATO-G",
                        "REASIGNAR",
                        "2B",
                        "Rotación operativa",
                        despacho.estado().get("revision").toString());
        var r = despacho.ordenar(p, "admin-pruebas");
        assertEquals("PENDIENTE", r.get("estado"));
        assertEquals(r.get("orden"), despacho.ordenar(p, "admin-pruebas").get("orden"));
        assertEquals(
                1,
                rfid.panel("REAL", "REAL").ocupacionAndenes().stream()
                        .filter(b -> b.idAnden().equals("2A"))
                        .findFirst()
                        .orElseThrow()
                        .ocupacion());
        assertThrows(
                com.sotransco.telemetria.backend.FalloApi.class,
                () ->
                        despacho.ordenar(
                                new com.sotransco.telemetria.backend.DespachoBackend.Orden(
                                        "orden-1",
                                        "CONTRATO-G",
                                        "REASIGNAR",
                                        "2A",
                                        "Otro",
                                        p.expectedVersion()),
                                "admin-pruebas"));
        real("real-confirmacion", "ENTRADA_POSICION", 2, Instant.now().plusSeconds(1));
        assertEquals("CONFIRMADA", despacho.buscar("orden-1").get("estado"));
        assertNotNull(despacho.buscar("orden-1").get("lectura_orden"));
    }

    @Test
    void despachoRechazaVersionViejaDestinoIncompatibleYAccesoSinPermiso() {
        prepararReasignacion();
        var p =
                new com.sotransco.telemetria.backend.DespachoBackend.Orden(
                        "orden-vieja", "CONTRATO-G", "REASIGNAR", "2B", "Prueba", "vieja");
        assertEquals("RECHAZADA", despacho.ordenar(p, "admin-pruebas").get("estado"));
        var incompatible =
                new com.sotransco.telemetria.backend.DespachoBackend.Orden(
                        "orden-incompatible",
                        "CONTRATO-G",
                        "REASIGNAR",
                        "EXT-IDA",
                        "Prueba",
                        despacho.estado().get("revision").toString());
        assertEquals("RECHAZADA", despacho.ordenar(incompatible, "admin-pruebas").get("estado"));
        assertEquals(
                HttpStatus.FORBIDDEN,
                rest.exchange(
                                "/api/despacho/ordenes",
                                HttpMethod.POST,
                                new HttpEntity<>(p, acceso(token("conductor-pruebas"))),
                                Map.class)
                        .getStatusCode());
        assertEquals(
                HttpStatus.UNAUTHORIZED,
                rest.getForEntity("/api/despacho", Map.class).getStatusCode());
    }

    @Test
    void reservaCapacidadYCancelaSinModificarOcupacion() {
        prepararReasignacion();
        var p =
                new com.sotransco.telemetria.backend.DespachoBackend.Orden(
                        "reserva-1",
                        "CONTRATO-G",
                        "REASIGNAR",
                        "2B",
                        "Prueba",
                        despacho.estado().get("revision").toString());
        assertEquals("PENDIENTE", despacho.ordenar(p, "admin-pruebas").get("estado"));
        SqlBackend.escritura(
                con -> {
                    SqlBackend.actualizar(
                            con,
                            "INSERT OR REPLACE INTO"
                                + " tbl_autobuses(id,id_interno,nombre_visible,placa,ramal,uid_tag,capacidad,estado,activo)"
                                + " VALUES"
                                + " ('OTRA-G','otra-g','Otra','OTRA-G','RUTA_53G','UID-OTRA-G',50,'EN_CAMINO',1)");
                    return null;
                });
        assertEquals(
                true,
                rfid.recibir(
                                "REAL",
                                new com.sotransco.telemetria.backend.RfidBackend.Lectura(
                                        "otra-llegada",
                                        "otro-dispositivo",
                                        null,
                                        "UID-OTRA-G",
                                        1,
                                        Instant.now().toString(),
                                        "LLEGADA_SISTEMA",
                                        "otro-recorrido",
                                        null))
                        .get("aplicada"));
        var otra =
                new com.sotransco.telemetria.backend.DespachoBackend.Orden(
                        "reserva-2",
                        "OTRA-G",
                        "REASIGNAR",
                        "2B",
                        "Prueba",
                        despacho.estado().get("revision").toString());
        var rechazo = despacho.ordenar(otra, "admin-pruebas");
        assertEquals("RECHAZADA", rechazo.get("estado"));
        assertTrue(rechazo.get("detalle").toString().contains("capacidad"));
        assertEquals("CANCELADA", despacho.cancelar("reserva-1", "admin-pruebas").get("estado"));
        assertEquals("CANCELADA", despacho.cancelar("reserva-1", "admin-pruebas").get("estado"));
        assertEquals(
                1,
                rfid.panel("REAL", "REAL").ocupacionAndenes().stream()
                        .filter(b -> b.idAnden().equals("2A"))
                        .findFirst()
                        .orElseThrow()
                        .ocupacion());
    }

    @Test
    void liberacionExteriorEsperaSalidaRfid() {
        SqlBackend.escritura(
                con -> {
                    SqlBackend.actualizar(
                            con,
                            "INSERT OR REPLACE INTO"
                                + " tbl_autobuses(id,id_interno,nombre_visible,placa,ramal,uid_tag,capacidad,estado,activo)"
                                + " VALUES"
                                + " ('EXTERIOR-C','exterior-c','Exterior','EXT-C','RUTA_53C','UID-EXT-C',50,'EN_CAMINO',1)");
                    return null;
                });
        Instant t = Instant.now().minusSeconds(5);
        for (String tipo : List.of("LLEGADA_SISTEMA", "ENTRADA_POSICION"))
            assertEquals(
                    true,
                    rfid.recibir(
                                    "REAL",
                                    new com.sotransco.telemetria.backend.RfidBackend.Lectura(
                                            tipo,
                                            "ext-device",
                                            null,
                                            "UID-EXT-C",
                                            7,
                                            t.toString(),
                                            tipo,
                                            "ext-recorrido",
                                            null))
                            .get("aplicada"));
        var p =
                new com.sotransco.telemetria.backend.DespachoBackend.Orden(
                        "liberar-1",
                        "EXTERIOR-C",
                        "LIBERAR_EXTERIOR",
                        null,
                        "Salida autorizada",
                        despacho.estado().get("revision").toString());
        assertEquals("PENDIENTE", despacho.ordenar(p, "admin-pruebas").get("estado"));
        assertEquals(
                1,
                rfid.panel("REAL", "REAL").ocupacionAndenes().stream()
                        .filter(b -> b.idAnden().equals("EXT-IDA"))
                        .findFirst()
                        .orElseThrow()
                        .ocupacion());
        assertEquals(
                true,
                rfid.recibir(
                                "REAL",
                                new com.sotransco.telemetria.backend.RfidBackend.Lectura(
                                        "salida-ext",
                                        "ext-device",
                                        null,
                                        "UID-EXT-C",
                                        7,
                                        Instant.now().plusSeconds(1).toString(),
                                        "SALIDA_POSICION",
                                        "ext-recorrido",
                                        null))
                        .get("aplicada"));
        assertEquals("CONFIRMADA", despacho.buscar("liberar-1").get("estado"));
        assertEquals(
                0,
                rfid.panel("REAL", "REAL").ocupacionAndenes().stream()
                        .filter(b -> b.idAnden().equals("EXT-IDA"))
                        .findFirst()
                        .orElseThrow()
                        .ocupacion());
    }

    @Test
    void intercambioExteriorCalculaDuracionSeparadaDeTerminal() {
        SqlBackend.escritura(
                con -> {
                    SqlBackend.actualizar(
                            con,
                            """
INSERT OR REPLACE INTO tbl_autobuses(id,id_interno,nombre_visible,placa,ramal,uid_tag,capacidad,estado,activo)
VALUES ('EXTERIOR-C-INTERCAMBIO','exterior-c-intercambio','Exterior intercambio','EXT-C-INTERCAMBIO','RUTA_53C','UID-EXT-C-INTERCAMBIO',50,'EN_CAMINO',1)
""");
                    return null;
                });
        Instant base = Instant.parse("2026-11-06T21:40:00Z");
        assertEquals(
                true,
                rfid.recibir(
                                "PRUEBA",
                                new com.sotransco.telemetria.backend.RfidBackend.Lectura(
                                        "ext-inicio",
                                        "ext-device",
                                        "exterior-contrato",
                                        "UID-EXT-C-INTERCAMBIO",
                                        7,
                                        base.toString(),
                                        "INICIO_INTERCAMBIO_EXTERIOR",
                                        "ext-recorrido",
                                        null))
                        .get("aplicada"));
        assertEquals(
                true,
                rfid.recibir(
                                "PRUEBA",
                                new com.sotransco.telemetria.backend.RfidBackend.Lectura(
                                        "ext-fin",
                                        "ext-device",
                                        "exterior-contrato",
                                        "UID-EXT-C-INTERCAMBIO",
                                        7,
                                        base.plusMillis(53090).toString(),
                                        "FIN_INTERCAMBIO_EXTERIOR",
                                        "ext-recorrido",
                                        null))
                        .get("aplicada"));
        var metricas =
                metricasBackend.observado(
                        "PRUEBA",
                        "exterior-contrato",
                        base.minusSeconds(1).toString(),
                        base.plusSeconds(60).toString());
        var porRamal = (List<Map<String, Object>>) metricas.get("porRamal");
        var exterior = (Map<String, Object>) porRamal.getFirst().get("intercambioExterior");
        assertEquals(1L, exterior.get("muestras"));
        assertEquals(53.09, ((Number) exterior.get("mediaSegundos")).doubleValue(), 1e-6);
        assertEquals(0L, ((Number) porRamal.getFirst().get("llegadas")).longValue());
        var panelExterior = rfid.panel("PRUEBA", "exterior-contrato").intercambioExterior();
        assertEquals(1L, panelExterior.get("muestras"));
        assertEquals(53.09, ((Number) panelExterior.get("mediaSegundos")).doubleValue(), 1e-6);
        var resumen =
                historicoBackend.obtenerResumen(
                        "2026-11-06", "2026-11-06", "PRUEBA", "exterior-contrato");
        var registros = (List<Map<String, Object>>) resumen.get("registros");
        assertEquals("1 viajes", registros.getFirst().get("viajesCompletados"));
        var detalle =
                historicoBackend.obtenerDetalleDia(
                        "2026-11-06", "ALL", "COMPLETA", "PRUEBA", "exterior-contrato");
        var kpis = (Map<String, Map<String, Object>>) detalle.get("kpis");
        assertEquals(1, kpis.get("ALL").get("viajesCompletados"));
        var vacio =
                historicoBackend.obtenerBloque(
                        "2026-11-06", "ALL", "COMPLETA", "PRUEBA", "otro-canal");
        assertTrue(((List<?>) vacio.get("intercambiosExteriores")).isEmpty());
        // The scientific workflow captures all raw events and never rewrites RFID rows.
        var antes =
                SqlBackend.tx(
                        con ->
                                SqlBackend.filas(
                                        con, "SELECT * FROM tbl_rfid_recibidas ORDER BY orden"));
        var caso =
                laboratorioAuditable.preparar(
                        new com.sotransco.telemetria.backend.LaboratorioAuditable.Preparacion(
                                "2026-11-06", "PRUEBA", "exterior-contrato"),
                        "admin-pruebas");
        var condiciones =
                new com.sotransco.telemetria.backend.AnalisisCientifico.Condiciones(
                        false, "", 0, 1.25, "No inferir llegadas ausentes", "SIN_PERFIL", "");
        var ejecucion =
                laboratorioAuditable.ejecutar(
                        new com.sotransco.telemetria.backend.LaboratorioAuditable.Ejecucion(
                                caso.get("id").toString(), List.of("RUTA_53C"), condiciones),
                        "admin-pruebas");
        assertEquals("EVIDENCIA_INSUFICIENTE", ejecucion.get("estado"));
        assertEquals(true, ejecucion.get("integridadVerificada"));
        assertEquals(1, laboratorioAuditable.listar("PRUEBA", "exterior-contrato").size());
        assertTrue(laboratorioAuditable.listar("PRUEBA", "canal-ajeno").isEmpty());
        assertThrows(
                IllegalStateException.class,
                () ->
                        SqlBackend.tx(
                                con ->
                                        SqlBackend.actualizar(
                                                con,
                                                "UPDATE tbl_laboratorio_casos SET"
                                                    + " snapshot_json='{}' WHERE id=?",
                                                caso.get("id"))));
        assertThrows(
                IllegalStateException.class,
                () ->
                        SqlBackend.tx(
                                con ->
                                        SqlBackend.actualizar(
                                                con,
                                                "DELETE FROM tbl_laboratorio_ejecuciones WHERE"
                                                    + " id=?",
                                                ejecucion.get("id"))));
        assertEquals(
                antes,
                SqlBackend.tx(
                        con ->
                                SqlBackend.filas(
                                        con, "SELECT * FROM tbl_rfid_recibidas ORDER BY orden")));
    }

    @Test
    void paginaRfidNoRepiteEventosAlInsertarNuevasLecturas() {
        prepararReasignacion();
        var primera = rfid.pagina("REAL", "REAL", Long.MAX_VALUE, 2);
        rfid.recibir(
                "REAL",
                new com.sotransco.telemetria.backend.RfidBackend.Lectura(
                        "deteccion-nueva",
                        "dispositivo-real",
                        null,
                        "UID-CONTRATO-G",
                        1,
                        Instant.now().toString(),
                        "DETECCION",
                        null,
                        null));
        var segunda = rfid.pagina("REAL", "REAL", ((Number) primera.get("antes")).longValue(), 2);
        assertEquals(true, primera.get("hayMas"));
        assertEquals(false, segunda.get("hayMas"));
        assertEquals(2, ((List<?>) segunda.get("items")).size());
    }

    @Test
    void settingsExigeSesionYAdministrador() {
        assertEquals(
                HttpStatus.UNAUTHORIZED,
                rest.getForEntity("/api/settings", Map.class).getStatusCode());
        String conductor = token("conductor-pruebas");
        assertEquals(
                HttpStatus.FORBIDDEN,
                rest.exchange(
                                "/api/settings",
                                HttpMethod.GET,
                                new HttpEntity<>(acceso(conductor)),
                                Map.class)
                        .getStatusCode());
        String admin = token("admin-pruebas");
        assertEquals(
                HttpStatus.OK,
                rest.exchange(
                                "/api/settings",
                                HttpMethod.GET,
                                new HttpEntity<>(acceso(admin)),
                                Map.class)
                        .getStatusCode());
        rest.exchange(
                "/api/auth/logout", HttpMethod.POST, new HttpEntity<>(acceso(admin)), Map.class);
        assertEquals(
                HttpStatus.UNAUTHORIZED,
                rest.exchange(
                                "/api/settings",
                                HttpMethod.GET,
                                new HttpEntity<>(acceso(admin)),
                                Map.class)
                        .getStatusCode());
    }

    @SuppressWarnings("unchecked")
    @Test
    void observacionCambiaDePosicionSinBloquearAlConductor() {
        Instant base = Instant.parse("2026-11-06T21:40:00Z");
        assertEquals(
                true,
                enviar(evento("llegada", "LLEGADA_SISTEMA", 1, base)).getBody().get("aplicada"));
        enviar(evento("entrada-a", "ENTRADA_POSICION", 1, base.plusSeconds(10)));
        var entrada = evento("entrada-b", "ENTRADA_POSICION", 2, base.plusSeconds(20));
        var aplicada = enviar(entrada);
        assertEquals(true, aplicada.getBody().get("aplicada"));
        assertEquals(true, enviar(entrada).getBody().get("duplicado"));
        var alterada = new LinkedHashMap<>(entrada);
        alterada.put("idLector", 1);
        assertEquals(HttpStatus.CONFLICT, enviar(alterada).getStatusCode());
        HttpHeaders h = acceso(token("admin-pruebas"));
        var panel =
                rest.exchange(
                                "/api/observaciones/pruebas/panel?canal=canal-contrato",
                                HttpMethod.GET,
                                new HttpEntity<>(h),
                                Map.class)
                        .getBody();
        var posiciones = (List<Map<String, Object>>) panel.get("ocupacionAndenes");
        assertEquals(
                0,
                ((Number)
                                posiciones.stream()
                                        .filter(p -> p.get("idAnden").equals("2A"))
                                        .findFirst()
                                        .orElseThrow()
                                        .get("ocupacion"))
                        .intValue());
        assertEquals(
                1,
                ((Number)
                                posiciones.stream()
                                        .filter(p -> p.get("idAnden").equals("2B"))
                                        .findFirst()
                                        .orElseThrow()
                                        .get("ocupacion"))
                        .intValue());
        var real =
                rest.exchange(
                                "/api/telemetria/estado",
                                HttpMethod.GET,
                                new HttpEntity<>(h),
                                Map.class)
                        .getBody();
        assertTrue(
                ((List<Map<String, Object>>) real.get("ocupacionAndenes"))
                        .stream().allMatch(p -> ((Number) p.get("ocupacion")).intValue() == 0));
    }

    @SuppressWarnings("unchecked")
    @Test
    void muSeCalculaDesdeDuracionYNoDesdeDespachos() {
        Instant base = Instant.now().minusSeconds(21 * 60);
        String[] tipos = {
            "LLEGADA_SISTEMA",
            "INICIO_ESPERA",
            "FIN_ESPERA",
            "ENTRADA_POSICION",
            "INICIO_SERVICIO",
            "FIN_SERVICIO",
            "SALIDA_POSICION",
            "SALIDA_SISTEMA"
        };
        int[] minutos = {0, 0, 2, 2, 2, 6, 7, 8};
        for (int i = 0; i < tipos.length; i++) {
            var p = evento("m-" + i, tipos[i], 1, base.plusSeconds(minutos[i] * 60));
            if (tipos[i].endsWith("SERVICIO")) p.put("fase", "ABORDAJE");
            var respuesta = enviar(p);
            assertEquals(HttpStatus.OK, respuesta.getStatusCode());
            assertEquals(true, respuesta.getBody().get("aplicada"));
        }
        String url =
                "/api/metricas/pruebas?canal=canal-contrato&desde="
                        + base
                        + "&hasta="
                        + base.plusSeconds(20 * 60);
        var r =
                rest.exchange(
                                url,
                                HttpMethod.GET,
                                new HttpEntity<>(acceso(token("admin-pruebas"))),
                                Map.class)
                        .getBody();
        var fila = ((List<Map<String, Object>>) r.get("porRamal")).get(0);
        assertEquals(0.05, ((Number) fila.get("lambda")).doubleValue(), 1e-6);
        assertEquals(0.05, ((Number) fila.get("tasaSalidas")).doubleValue(), 1e-6);
        assertEquals(0.2, ((Number) fila.get("muServicio")).doubleValue(), 1e-6);
        assertEquals(
                2.0,
                ((Number) ((Map<?, ?>) fila.get("esperaEnColaPorRecorrido")).get("mediaMinutos"))
                        .doubleValue(),
                1e-6);
    }
}
