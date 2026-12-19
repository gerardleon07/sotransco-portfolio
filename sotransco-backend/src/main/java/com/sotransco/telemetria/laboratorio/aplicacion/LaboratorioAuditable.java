package com.sotransco.telemetria.laboratorio.aplicacion;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sotransco.telemetria.administracion.sqlite.SettingsDAO;
import com.sotransco.telemetria.infraestructura.sqlite.EsquemaBackend;
import com.sotransco.telemetria.infraestructura.sqlite.SqlBackend;
import com.sotransco.telemetria.operacion.dominio.ConfiguracionOperacion;
import com.sotransco.telemetria.web.FalloApi;

import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.*;
import java.util.*;

/** Independent append-only scientific records. Operational tables are only read. */
@Service
public class LaboratorioAuditable {
    private final ObjectMapper json;
    private final SettingsDAO settings;

    public record Preparacion(String fecha, String entorno, String canal) {}

    public record Ejecucion(
            String casoId,
            List<String> rutas,
            AnalisisCientifico.Condiciones condiciones,
            String analisisOrigenId,
            Double umbralIntervaloMinutos) {
        public Ejecucion(
                String casoId, List<String> rutas, AnalisisCientifico.Condiciones condiciones) {
            this(casoId, rutas, condiciones, null, null);
        }
    }

    public LaboratorioAuditable(EsquemaBackend esquema, ObjectMapper json, SettingsDAO settings) {
        this.json = json;
        this.settings = settings;
        SqlBackend.tx(
                con -> {
                    try (var st = con.createStatement()) {
                        st.execute(
                                """
CREATE TABLE IF NOT EXISTS tbl_laboratorio_casos (
id TEXT PRIMARY KEY, creado_ms INTEGER NOT NULL, usuario TEXT NOT NULL,
fecha TEXT NOT NULL, entorno TEXT NOT NULL, canal TEXT NOT NULL,
snapshot_json TEXT NOT NULL, huella TEXT NOT NULL)
""");
                        st.execute(
                                """
CREATE TABLE IF NOT EXISTS tbl_laboratorio_ejecuciones (
id TEXT PRIMARY KEY, caso_id TEXT NOT NULL REFERENCES tbl_laboratorio_casos(id),
creado_ms INTEGER NOT NULL, usuario TEXT NOT NULL, estado TEXT NOT NULL,
documento_json TEXT NOT NULL, huella TEXT NOT NULL)
""");
                        for (String tabla :
                                List.of("tbl_laboratorio_casos", "tbl_laboratorio_ejecuciones"))
                            for (String accion : List.of("UPDATE", "DELETE"))
                                st.execute(
                                        "CREATE TRIGGER IF NOT EXISTS "
                                                + tabla
                                                + "_no_"
                                                + accion
                                                + " BEFORE "
                                                + accion
                                                + " ON "
                                                + tabla
                                                + " BEGIN SELECT RAISE(ABORT,'Registro científico"
                                                + " inmutable'); END");
                    }
                    return null;
                });
    }

    public Map<String, Object> preparar(Preparacion p, String usuario) {
        LocalDate fecha;
        try {
            fecha = LocalDate.parse(p.fecha());
        } catch (Exception ex) {
            throw FalloApi.invalido("Fecha requerida: YYYY-MM-DD");
        }
        if (!Set.of("REAL", "PRUEBA").contains(Objects.toString(p.entorno(), ""))
                || p.canal() == null
                || p.canal().isBlank()
                || p.canal().length() > 100
                || p.entorno().equals("REAL") && !p.canal().equals("REAL"))
            throw FalloApi.invalido("Fuente histórica inválida");
        long
                desde =
                        fecha.atStartOfDay(ZoneId.of("America/El_Salvador"))
                                .toInstant()
                                .toEpochMilli(),
                hasta = desde + 86400000L;
        var puntos = settings.configuracion().puntos();
        Map<String, Object> snapshot =
                SqlBackend.tx(
                        con -> {
                            var lecturas =
                                    SqlBackend.filas(
                                            con,
                                            """
SELECT * FROM tbl_rfid_recibidas WHERE entorno=? AND canal=? AND instante_ms>=? AND instante_ms<?
ORDER BY instante_ms,orden LIMIT 100001
""",
                                            p.entorno(),
                                            p.canal(),
                                            desde,
                                            hasta);
                            if (lecturas.isEmpty())
                                throw FalloApi.invalido(
                                        "No hay lecturas de ese día en la fuente seleccionada");
                            if (lecturas.size() > 100000)
                                throw FalloApi.invalido(
                                        "La jornada supera 100000 lecturas; requiere procesamiento"
                                                + " por lotes");
                            var contexto =
                                    SqlBackend.filas(
                                            con,
                                            """
SELECT e.* FROM tbl_rfid_recibidas e
WHERE e.entorno=? AND e.canal=? AND e.instante_ms<? AND e.aplicada=1
  AND e.instante_ms >= (SELECT MAX(a.instante_ms) FROM tbl_rfid_recibidas a
    WHERE a.entorno=e.entorno AND a.canal=e.canal AND a.bus_id_interno=e.bus_id_interno
      AND a.tipo='LLEGADA_SISTEMA' AND a.aplicada=1 AND a.instante_ms<?)
  AND EXISTS (SELECT 1 FROM tbl_rfid_recibidas d WHERE d.entorno=e.entorno AND d.canal=e.canal
    AND d.uid_tag=e.uid_tag AND d.recorrido_id=e.recorrido_id AND d.instante_ms>=? AND d.instante_ms<?)
ORDER BY e.instante_ms,e.orden LIMIT 100001
""",
                                            p.entorno(),
                                            p.canal(),
                                            desde,
                                            desde,
                                            desde,
                                            hasta);
                            if (contexto.size() > 100000)
                                throw FalloApi.invalido("Contexto previo demasiado grande");
                            Map<String, Object> s = new LinkedHashMap<>();
                            s.put("version", 1);
                            s.put("fecha", p.fecha());
                            s.put("entorno", p.entorno());
                            s.put("canal", p.canal());
                            s.put("zonaHoraria", "America/El_Salvador");
                            s.put("desdeMs", desde);
                            s.put("hastaMs", hasta);
                            s.put("lecturas", lecturas);
                            s.put("contextoPrevio", contexto);
                            s.put("puntos", puntos);
                            s.put("capturadoEn", Instant.now().toString());
                            return s;
                        });
        String id = UUID.randomUUID().toString(),
                serialized = serializar(snapshot),
                hash = hash(serialized);
        SqlBackend.escritura(
                con -> {
                    SqlBackend.actualizar(
                            con,
                            "INSERT INTO tbl_laboratorio_casos VALUES (?,?,?,?,?,?,?,?)",
                            id,
                            System.currentTimeMillis(),
                            usuario,
                            p.fecha(),
                            p.entorno(),
                            p.canal(),
                            serialized,
                            hash);
                    return null;
                });
        return caso(id);
    }

    @SuppressWarnings("unchecked")
    private AnalisisCientifico.Datos datos(Map<String, Object> snapshot) {
        return AnalisisCientifico.observar(
                (List<Map<String, Object>>) snapshot.get("lecturas"),
                (List<Map<String, Object>>) snapshot.get("contextoPrevio"),
                puntos(snapshot),
                ((Number) snapshot.get("desdeMs")).longValue(),
                ((Number) snapshot.get("hastaMs")).longValue());
    }

    private List<ConfiguracionOperacion.Punto> puntos(Map<String, Object> snapshot) {
        return json.convertValue(
                snapshot.get("puntos"), new TypeReference<List<ConfiguracionOperacion.Punto>>() {});
    }

    public Map<String, Object> caso(String id) {
        Map<String, Object> fila =
                SqlBackend.tx(
                        con ->
                                SqlBackend.fila(
                                        con, "SELECT * FROM tbl_laboratorio_casos WHERE id=?", id));
        if (fila == null) throw new FalloApi(404, "CASO_NO_ENCONTRADO", "No existe el caso");
        String raw = fila.get("snapshot_json").toString();
        verificar(raw, fila.get("huella").toString());
        Map<String, Object> snapshot = leer(raw);
        var d = datos(snapshot);
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("id", id);
        r.put("creadoMs", fila.get("creado_ms"));
        r.put("usuario", fila.get("usuario"));
        r.put("huella", fila.get("huella"));
        r.put("snapshotCanonico", raw);
        r.put("integridadVerificada", true);
        r.put("snapshot", snapshot);
        r.put("recorridos", d.recorridos());
        r.put("visitas", d.visitas());
        r.put("observado", d.observado());
        r.put("limitaciones", d.limites());
        r.put(
                "rutas",
                ((List<Map<String, Object>>) snapshot.get("lecturas"))
                        .stream()
                                .map(x -> Objects.toString(x.get("ramal_snapshot"), ""))
                                .filter(x -> !x.isBlank())
                                .distinct()
                                .sorted()
                                .toList());
        return r;
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> ejecutar(Ejecucion p, String usuario) {
        if (p == null || p.casoId() == null) throw FalloApi.invalido("Caso requerido");
        var caso = caso(p.casoId());
        var snapshot = (Map<String, Object>) caso.get("snapshot");
        boolean automatico = p.condiciones() == null;
        if (p.rutas() == null
                || p.rutas().isEmpty()
                || !((List<?>) caso.get("rutas")).containsAll(p.rutas()))
            throw FalloApi.invalido("Selecciona rutas presentes en la copia del día");
        if (p.analisisOrigenId() != null) {
            var origen = ejecucion(p.analisisOrigenId());
            var doc = (Map<String, Object>) origen.get("documento");
            if (automatico
                    || !p.casoId().equals(doc.get("casoId"))
                    || !Objects.equals(p.rutas(), doc.get("rutas"))
                    || !"ANALISIS_DIA".equals(doc.get("tipo"))
                    || "FALLIDO".equals(origen.get("estado")))
                throw FalloApi.invalido(
                        "La propuesta debe conservar el caso y las rutas del análisis de origen");
        }
        double umbral = p.umbralIntervaloMinutos() == null ? 5.0 : p.umbralIntervaloMinutos();
        if (!Double.isFinite(umbral) || umbral <= 0 || umbral > 120)
            throw FalloApi.invalido("Umbral requerido entre 0 y 120 minutos");
        // Validation failures are returned as 4xx; numerical/model failures become immutable failed
        // executions.
        Map<String, Object> resultado;
        String estado;
        try {
            resultado =
                    automatico
                            ? AnalisisCientifico.analizarDia(
                                    datos(snapshot), p.rutas(), puntos(snapshot), 1440)
                            : AnalisisCientifico.evaluar(
                                    datos(snapshot),
                                    p.rutas(),
                                    puntos(snapshot),
                                    p.condiciones(),
                                    1440);
            if (automatico) {
                var visitas =
                        datos(snapshot).visitas().stream()
                                .filter(v -> p.rutas().contains(v.ramal()))
                                .toList();
                resultado.put("intervalos53C", AnalisisCientifico.intervalos53C(visitas, umbral));
                var bloqueo =
                        AnalisisCientifico.bloqueo53C(
                                visitas, "PRUEBA".equals(snapshot.get("entorno")));
                resultado.put("bloqueo53C", bloqueo);
                var carriles = (List<Map<String, Object>>) bloqueo.get("carriles");
                if (!carriles.isEmpty()) {
                    long superan =
                            carriles.stream()
                                    .filter(x -> "SUPERA_METAS".equals(x.get("estado")))
                                    .count();
                    long pendientes =
                            carriles.stream()
                                    .filter(x -> "NO_EVALUABLE".equals(x.get("estado")))
                                    .count();
                    resultado.put(
                            "conclusion",
                            "53C: "
                                    + superan
                                    + " carril(es) superan las metas experimentales y "
                                    + pendientes
                                    + " no son evaluables. Se exige duración <=60 s en al menos el"
                                    + " 80 % de los intercambios y bloqueo acumulado <=60 s por"
                                    + " intercambio registrado. Cada carril se evalúa"
                                    + " independientemente.");
                    resultado.put(
                            "propuesta",
                            superan > 0
                                    ? "Revisar los intercambios que exceden 60 segundos y estudiar"
                                          + " una posición de atención fuera del carril de"
                                          + " circulación, si su viabilidad física y operativa se"
                                          + " documenta. No reducir arbitrariamente los tiempos de"
                                          + " pasajeros ni afirmar mejoras de tráfico sin"
                                          + " validación."
                                    : "Conservar el detalle por intercambio y ampliar la"
                                          + " observación coordinada con la terminal. Cumplir estas"
                                          + " metas experimentales no demuestra ausencia de"
                                          + " congestión real.");
                }
            }
            estado =
                    (automatico
                                    ? Boolean.TRUE.equals(resultado.get("sinMuestras"))
                                    : !((List<?>) resultado.get("bloqueosModelo")).isEmpty())
                            ? "EVIDENCIA_INSUFICIENTE"
                            : "COMPLETADO";
        } catch (FalloApi ex) {
            throw ex;
        } catch (RuntimeException ex) {
            System.getLogger(getClass().getName())
                    .log(
                            System.Logger.Level.ERROR,
                            "Fallo de análisis científico para caso " + p.casoId(),
                            ex);
            resultado =
                    Map.of(
                            "error",
                            "No se pudo completar el cálculo; conserva este ID para revisión. Las"
                                    + " lecturas originales no se modificaron.");
            estado = "FALLIDO";
        }
        Map<String, Object> documento = new LinkedHashMap<>();
        documento.put("versionMetodo", AnalisisCientifico.VERSION);
        documento.put("casoId", p.casoId());
        documento.put("huellaCaso", caso.get("huella"));
        documento.put("usuario", usuario);
        documento.put("creadoEn", Instant.now().toString());
        documento.put("umbralIntervaloMinutos", umbral);
        documento.put("tipo", automatico ? "ANALISIS_DIA" : "PROPUESTA");
        documento.put("analisisOrigenId", p.analisisOrigenId());
        documento.put("rutas", p.rutas());
        documento.put(
                "condiciones",
                automatico ? AnalisisCientifico.criteriosPredeterminados() : p.condiciones());
        documento.put("resultado", resultado);
        documento.put("formulas", formulas());
        String id = UUID.randomUUID().toString(), raw = serializar(documento), huella = hash(raw);
        String estadoFinal = estado;
        SqlBackend.escritura(
                con -> {
                    SqlBackend.actualizar(
                            con,
                            "INSERT INTO tbl_laboratorio_ejecuciones VALUES (?,?,?,?,?,?,?)",
                            id,
                            p.casoId(),
                            System.currentTimeMillis(),
                            usuario,
                            estadoFinal,
                            raw,
                            huella);
                    return null;
                });
        return ejecucion(id);
    }

    public List<Map<String, Object>> listar(String entorno, String canal) {
        return SqlBackend.tx(
                con ->
                        SqlBackend.filas(
                                con,
                                """
SELECT e.id,e.caso_id,e.creado_ms,e.usuario,e.estado,c.fecha,c.entorno,c.canal,
       json_extract(e.documento_json,'$.rutas') rutas,
       json_extract(e.documento_json,'$.tipo') tipo
FROM tbl_laboratorio_ejecuciones e JOIN tbl_laboratorio_casos c ON c.id=e.caso_id
WHERE c.entorno=? AND c.canal=? ORDER BY e.creado_ms DESC,e.id LIMIT 100
""",
                                entorno,
                                canal));
    }

    public Map<String, Object> ejecucion(String id) {
        var fila =
                SqlBackend.tx(
                        con ->
                                SqlBackend.fila(
                                        con,
                                        "SELECT * FROM tbl_laboratorio_ejecuciones WHERE id=?",
                                        id));
        if (fila == null)
            throw new FalloApi(404, "ANALISIS_NO_ENCONTRADO", "No existe el análisis");
        String raw = fila.get("documento_json").toString();
        verificar(raw, fila.get("huella").toString());
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("id", id);
        r.put("estado", fila.get("estado"));
        r.put("huella", fila.get("huella"));
        r.put("documentoCanonico", raw);
        r.put("integridadVerificada", true);
        r.put("documento", leer(raw));
        r.put("caso", caso(fila.get("caso_id").toString()));
        return r;
    }

    private Map<String, Object> formulas() {
        return Map.of(
                "espera",
                "W=b-a, solo llegada al recurso explícita; en escenarios se separa disponibilidad"
                        + " del autobús",
                "servicio",
                "S=f-b; la ocupación completa de posición se reporta por separado del servicio de"
                        + " pasajeros",
                "tiempoPunto",
                "T=f-a=W+S para un autobús disponible",
                "colaMedia",
                "Integral de Q(t) / T; incluye la espera de pendientes dentro del horizonte",
                "utilizacion",
                "Tiempo ocupado de cada unidad / tiempo disponible de esa unidad",
                "falloParada",
                "100 * llegadas sin posición compatible libre / llegadas",
                "mejora",
                "100*(base-alternativa)/base, solo con base positiva",
                "regularidad",
                "h entre inicios por ruta y sentido; CV=s_h/media(h), media>0",
                "referencia",
                "TCQSM, segunda edición, parte 4, página 4-9. Referencias técnicas de diseño, no"
                        + " límites legales salvadoreños.",
                "referenciaUrl",
                "https://onlinepubs.trb.org/onlinepubs/tcrp/docs/tcrp100/Part4.pdf");
    }

    private String serializar(Object o) {
        try {
            return json.writeValueAsString(o);
        } catch (Exception ex) {
            throw new IllegalStateException("No se pudo serializar la evidencia", ex);
        }
    }

    private Map<String, Object> leer(String s) {
        try {
            return json.readValue(s, new TypeReference<Map<String, Object>>() {});
        } catch (Exception ex) {
            throw new IllegalStateException("Evidencia ilegible", ex);
        }
    }

    private static String hash(String s) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private void verificar(String raw, String hash) {
        if (!hash(raw).equals(hash))
            throw new FalloApi(
                    409,
                    "INTEGRIDAD_NO_VERIFICADA",
                    "La evidencia guardada no coincide con su huella");
    }
}
