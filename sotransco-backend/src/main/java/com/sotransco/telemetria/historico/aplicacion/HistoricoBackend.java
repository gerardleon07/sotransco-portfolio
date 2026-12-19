package com.sotransco.telemetria.historico.aplicacion;

import com.sotransco.telemetria.administracion.sqlite.SettingsDAO;
import com.sotransco.telemetria.infraestructura.sqlite.EsquemaBackend;
import com.sotransco.telemetria.infraestructura.sqlite.SqlBackend;
import com.sotransco.telemetria.metricas.aplicacion.MetricasBackend;
import com.sotransco.telemetria.operacion.dominio.ConfiguracionOperacion;
import com.sotransco.telemetria.operacion.dominio.Ramal;
import com.sotransco.telemetria.web.FalloApi;

import org.springframework.stereotype.Service;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Consulta jornadas observadas y prepara bloques reproducibles para el laboratorio. Las métricas se
 * calculan con MetricasBackend, que conserva las reglas de intervalos completos y separa datos
 * incompletos.
 */
@Service
public class HistoricoBackend {
    private static final ZoneId ZONA = ZoneId.of("America/El_Salvador");
    private static final DateTimeFormatter ISO = DateTimeFormatter.ISO_OFFSET_DATE_TIME;
    private final MetricasBackend metricas;
    private final SettingsDAO settings;

    public HistoricoBackend(
            EsquemaBackend esquema, MetricasBackend metricas, SettingsDAO settings) {
        this.metricas = metricas;
        this.settings = settings;
    }

    public Map<String, Object> obtenerResumen(String desde, String hasta) {
        return obtenerResumen(desde, hasta, "REAL", "REAL");
    }

    public Map<String, Object> obtenerResumen(
            String desde, String hasta, String entorno, String canal) {
        validarFuente(entorno, canal);
        return SqlBackend.tx(
                con -> {
                    LocalDate[] rango = rangoOpcional(desde, hasta);
                    List<Map<String, Object>> jornadas =
                            SqlBackend.filas(
                                    con,
                                    """
SELECT date(instante_ms / 1000, 'unixepoch', '-6 hours') fecha,
       COUNT(DISTINCT CASE WHEN tipo='LLEGADA_SISTEMA' AND aplicada=1 THEN recorrido_id END) viajes,
       SUM(CASE WHEN aplicada=0 THEN 1 ELSE 0 END) anomalías,
       COUNT(*) eventos
FROM tbl_rfid_recibidas
WHERE entorno=? AND canal=?
  AND (? IS NULL OR date(instante_ms / 1000, 'unixepoch', '-6 hours') >= ?)
  AND (? IS NULL OR date(instante_ms / 1000, 'unixepoch', '-6 hours') <= ?)
GROUP BY fecha ORDER BY fecha DESC LIMIT 90
""",
                                    entorno,
                                    canal,
                                    rango[0] == null ? null : rango[0].toString(),
                                    rango[0] == null ? null : rango[0].toString(),
                                    rango[1] == null ? null : rango[1].toString(),
                                    rango[1] == null ? null : rango[1].toString());

                    List<Map<String, Object>> registros = new ArrayList<>();
                    double sumaEspera = 0;
                    int diasConEspera = 0;
                    long totalViajes = 0;
                    boolean primero = true;
                    for (Map<String, Object> jornada : jornadas) {
                        String fecha = String.valueOf(jornada.get("fecha"));
                        Map<String, Object> datos =
                                metricas.observado(
                                        entorno,
                                        canal,
                                        inicio(fecha, "COMPLETA"),
                                        fin(fecha, "COMPLETA"));
                        Map<String, Object> agregado =
                                agregar((List<Map<String, Object>>) datos.get("porRamal"));
                        Number viajes = (Number) agregado.get("despachos");
                        if ("PRUEBA".equals(entorno)) {
                            Map<String, Object> bloque =
                                    bloqueExterior(fecha, "ALL", "COMPLETA", canal);
                            viajes = ((List<?>) bloque.get("intercambiosExteriores")).size();
                        }
                        Number espera = (Number) agregado.get("espera");
                        Number retraso = (Number) agregado.get("retraso");
                        totalViajes += viajes.longValue();
                        if (espera != null) {
                            sumaEspera += espera.doubleValue();
                            diasConEspera++;
                        }
                        long eventos = ((Number) jornada.get("eventos")).longValue();
                        long anomalias = ((Number) jornada.get("anomalías")).longValue();
                        String calidad = calidad(eventos, anomalias, viajes.longValue());

                        Map<String, Object> item = new LinkedHashMap<>();
                        item.put("fecha", formatearFechaLegible(fecha));
                        item.put("fechaIso", fecha);
                        item.put("viajesCompletados", viajes + " viajes");
                        item.put(
                                "esperaPromedio",
                                espera == null ? "—" : minutos(espera.doubleValue()));
                        item.put(
                                "retrasoPromedio",
                                retraso == null ? "—" : minutos(retraso.doubleValue()));
                        item.put("calidad", calidad);
                        item.put("calidadTexto", textoCalidad(calidad));
                        item.put(
                                "cobertura",
                                Map.of(
                                        "eventos",
                                        eventos,
                                        "anomalias",
                                        anomalias,
                                        "recorridosCompletos",
                                        viajes.longValue()));
                        item.put("esMasReciente", primero);
                        registros.add(item);
                        primero = false;
                    }

                    Map<String, Object> resumen = new LinkedHashMap<>();
                    resumen.put("diasAnalizados", registros.size() + " días");
                    resumen.put("volumenTotal", totalViajes + " viajes completados");
                    resumen.put(
                            "esperaConsolidada",
                            diasConEspera == 0
                                    ? "—"
                                    : minutos(sumaEspera / diasConEspera) + " prom.");
                    resumen.put("confiabilidadRfid", cobertura(registros));
                    return Map.of(
                            "versionContrato",
                            2,
                            "entorno",
                            entorno,
                            "canal",
                            canal,
                            "resumen",
                            resumen,
                            "registros",
                            registros,
                            "filtroFecha",
                            desde != null && hasta != null ? desde + " – " + hasta : "");
                });
    }

    public Map<String, Object> obtenerDetalleDia(
            String fecha, String rutaFiltro, String franjaFiltro) {
        return obtenerDetalleDia(fecha, rutaFiltro, franjaFiltro, "REAL", "REAL");
    }

    public Map<String, Object> obtenerDetalleDia(
            String fecha, String rutaFiltro, String franjaFiltro, String entorno, String canal) {
        validarFecha(fecha);
        validarFuente(entorno, canal);
        if ("PRUEBA".equals(entorno))
            return detalleExterior(fecha, rutaFiltro, franjaFiltro, canal);
        String ruta = rutaFiltro == null || rutaFiltro.isBlank() ? "ALL" : rutaFiltro;
        String franja = franjaFiltro == null || franjaFiltro.isBlank() ? "COMPLETA" : franjaFiltro;
        String desde = inicio(fecha, franja);
        String hasta = fin(fecha, franja);
        Map<String, Object> metricasDia = metricas.observado("REAL", "REAL", desde, hasta);
        List<Map<String, Object>> filas =
                filtrar((List<Map<String, Object>>) metricasDia.get("porRamal"), ruta);
        Map<String, Object> kpi = agregar(filas);

        List<Map<String, Object>> detalle = new ArrayList<>();
        List<Map<String, Object>> espera = new ArrayList<>();
        List<Map<String, Object>> viajes = new ArrayList<>();
        List<Map<String, Object>> atencion = new ArrayList<>();
        double maxEspera = filas.stream().mapToDouble(f -> valor(f, "espera")).max().orElse(0);
        long maxViajes =
                filas.stream()
                        .mapToLong(f -> ((Number) f.getOrDefault("despachos", 0)).longValue())
                        .max()
                        .orElse(0);
        List<Map<String, Object>> hallazgos = new ArrayList<>();
        for (Map<String, Object> f : filas) {
            String ramal = String.valueOf(f.get("ramal"));
            long despachos = ((Number) f.getOrDefault("despachos", 0)).longValue();
            Double esperaMedia = numero(f, "esperaEnColaPorRecorrido", "mediaMinutos");
            Double retraso = numero(f, "permanenciaSistema", "mediaMinutos");
            Double permanencia = numero(f, "permanenciaSistema", "mediaMinutos");
            long incompletos = ((Number) f.getOrDefault("intervalosIncompletos", 0)).longValue();
            detalle.add(
                    Map.of(
                            "ruta",
                            legible(ramal),
                            "viajes",
                            despachos,
                            "espera",
                            esperaMedia == null ? "Sin muestra" : minutos(esperaMedia),
                            "retraso",
                            retraso == null ? "Sin muestra" : minutos(retraso),
                            "permanencia",
                            permanencia == null ? "Sin muestra" : minutos(permanencia),
                            "muestrasValidas",
                            despachos));
            espera.add(
                    Map.of(
                            "ruta",
                            legible(ramal),
                            "valor",
                            esperaMedia == null ? 0 : esperaMedia,
                            "valorMax",
                            maxEspera));
            viajes.add(Map.of("ruta", legible(ramal), "valor", despachos, "valorMax", maxViajes));
            Map<String, Object> fases =
                    (Map<String, Object>) f.getOrDefault("fasesDePasajeros", Map.of());
            atencion.add(
                    Map.of(
                            "ruta",
                            legible(ramal),
                            "abordaje",
                            fase(fases, "ABORDAJE"),
                            "desembarque",
                            fase(fases, "DESEMBARQUE"),
                            "servicio",
                            fase(fases, "INTERCAMBIO"),
                            "muestrasAbordaje",
                            muestras(fases, "ABORDAJE"),
                            "muestrasDesembarque",
                            muestras(fases, "DESEMBARQUE")));
            if (incompletos > 0)
                hallazgos.add(
                        hallazgo(
                                ramal,
                                "Datos incompletos",
                                "Se detectaron "
                                        + incompletos
                                        + " intervalos incompletos; no se imputaron tiempos"
                                        + " faltantes.",
                                "MetricasBackend.intervalosIncompletos"));
            if (esperaMedia != null && esperaMedia >= 10)
                hallazgos.add(
                        hallazgo(
                                ramal,
                                "Espera elevada observada",
                                "La espera media observada alcanza "
                                        + minutos(esperaMedia)
                                        + ". Evalúa medidas operativas y compáralas en simulación.",
                                "MetricasBackend.esperaEnColaPorRecorrido"));
        }
        Map<String, Object> respuesta = new LinkedHashMap<>();
        respuesta.put("versionContrato", 2);
        respuesta.put("fecha", fecha);
        respuesta.put("titulo", "Operación del " + formatearFechaLegible(fecha));
        respuesta.put("subtitulo", "Datos observados · " + franja + " · zona America/El_Salvador");
        respuesta.put("rutaSeleccionada", ruta);
        respuesta.put("franjaSeleccionada", franja);
        respuesta.put("rutasFiltro", rutasCatalogo());
        respuesta.put("franjasHorarias", franjas());
        respuesta.put("kpis", Map.of(ruta, kpis(kpi)));
        respuesta.put("graficasEspera", espera);
        respuesta.put("graficasViajes", viajes);
        respuesta.put("detalleRutas", detalle);
        respuesta.put("atencionRutas", atencion);
        respuesta.put("hallazgos", hallazgos);
        respuesta.put("pendientesAlCierre", ((Number) kpi.get("incompletos")).longValue());
        respuesta.put("metodologia", metricasDia.get("metodologia"));
        return respuesta;
    }

    public Map<String, Object> obtenerBloque(String fecha, String rutaFiltro, String franjaFiltro) {
        return obtenerBloque(fecha, rutaFiltro, franjaFiltro, "REAL", "REAL");
    }

    public Map<String, Object> obtenerBloque(
            String fecha, String rutaFiltro, String franjaFiltro, String entorno, String canal) {
        validarFecha(fecha);
        validarFuente(entorno, canal);
        if ("PRUEBA".equals(entorno)) return bloqueExterior(fecha, rutaFiltro, franjaFiltro, canal);
        String ruta = rutaFiltro == null || rutaFiltro.isBlank() ? "ALL" : rutaFiltro;
        String franja = franjaFiltro == null || franjaFiltro.isBlank() ? "COMPLETA" : franjaFiltro;
        String desdeIso = inicio(fecha, franja), hastaIso = fin(fecha, franja);
        Instant desde = Instant.parse(desdeIso), hasta = Instant.parse(hastaIso);
        return SqlBackend.tx(
                con -> {
                    List<ConfiguracionOperacion.Punto> puntos = settings.configuracion().puntos();
                    Map<String, ConfiguracionOperacion.Punto> porCodigo = new HashMap<>();
                    puntos.forEach(p -> porCodigo.put(p.codigo(), p));
                    List<Map<String, Object>> filas =
                            SqlBackend.filas(
                                    con,
                                    """
SELECT recorrido_id,ramal_snapshot,codigo_anden_snapshot,tipo,fase,instante_ms
FROM tbl_rfid_recibidas
WHERE entorno='REAL' AND canal='REAL' AND aplicada=1
  AND instante_ms>=? AND instante_ms<? AND recorrido_id IS NOT NULL
ORDER BY instante_ms,orden
""",
                                    desde.toEpochMilli(),
                                    hasta.toEpochMilli());
                    List<Map<String, Object>> estadoInicial =
                            SqlBackend.filas(
                                    con,
                                    """
SELECT e.bus_id_interno,e.anden_id_interno,e.recorrido_id,e.estado,e.ultimo_ms,
       a.id,a.nombre_visible,a.placa,a.ramal,m.id_anden
FROM tbl_estado_observado e
JOIN tbl_autobuses a ON a.id_interno=e.bus_id_interno
LEFT JOIN tbl_mapeo_andenes m ON m.id_interno=e.anden_id_interno
WHERE e.entorno='REAL' AND e.canal='REAL' AND e.ultimo_ms<?
  AND e.estado<>'FUERA'
ORDER BY e.ultimo_ms
""",
                                    desde.toEpochMilli());
                    Map<String, List<Map<String, Object>>> recorridos = new LinkedHashMap<>();
                    for (Map<String, Object> f : filas) {
                        String ramal = String.valueOf(f.get("ramal_snapshot"));
                        if (!"ALL".equals(ruta)
                                && !ruta.equals(ramal)
                                && !ruta.equals(legible(ramal))) continue;
                        recorridos
                                .computeIfAbsent(
                                        String.valueOf(f.get("recorrido_id")),
                                        k -> new ArrayList<>())
                                .add(f);
                    }

                    List<Map<String, Object>> viajes = new ArrayList<>();
                    for (var entry : recorridos.entrySet()) {
                        List<Map<String, Object>> eventos = entry.getValue();
                        String ramal = String.valueOf(eventos.getFirst().get("ramal_snapshot"));
                        String codigoEntrada =
                                eventos.stream()
                                        .filter(e -> "ENTRADA_POSICION".equals(e.get("tipo")))
                                        .map(e -> String.valueOf(e.get("codigo_anden_snapshot")))
                                        .findFirst()
                                        .orElseGet(
                                                () ->
                                                        puntos.stream()
                                                                .filter(
                                                                        p ->
                                                                                p.ramales()
                                                                                        .contains(
                                                                                                ramal))
                                                                .map(
                                                                        ConfiguracionOperacion.Punto
                                                                                ::codigo)
                                                                .findFirst()
                                                                .orElse(null));
                        if (codigoEntrada == null) continue;
                        double llegada =
                                relativo(
                                        eventos.stream()
                                                .filter(
                                                        e ->
                                                                "LLEGADA_SISTEMA"
                                                                        .equals(e.get("tipo")))
                                                .mapToLong(
                                                        e ->
                                                                ((Number) e.get("instante_ms"))
                                                                        .longValue())
                                                .findFirst()
                                                .orElse(
                                                        ((Number)
                                                                        eventos.getFirst()
                                                                                .get("instante_ms"))
                                                                .longValue()),
                                        desde);
                        long salidaMs =
                                eventos.stream()
                                        .filter(e -> "SALIDA_SISTEMA".equals(e.get("tipo")))
                                        .mapToLong(e -> ((Number) e.get("instante_ms")).longValue())
                                        .findFirst()
                                        .orElse(0);
                        double salida = salidaMs == 0 ? llegada + 15 : relativo(salidaMs, desde);
                        double desembarque = duracion(eventos, "DESEMBARQUE", 2);
                        double abordaje = duracion(eventos, "ABORDAJE", 4);
                        double intercambio =
                                duracion(eventos, "INTERCAMBIO", desembarque + abordaje);
                        viajes.add(
                                Map.of(
                                        "id",
                                        entry.getKey(),
                                        "ramal",
                                        ramal,
                                        "entrada",
                                        codigoEntrada,
                                        "llegada",
                                        llegada,
                                        "salidaProgramada",
                                        Math.max(llegada, salida),
                                        "desembarque",
                                        desembarque,
                                        "abordaje",
                                        abordaje,
                                        "intercambio",
                                        intercambio));
                    }
                    List<Map<String, Object>> trazabilidad =
                            SqlBackend.filas(
                                    con,
                                    """
SELECT orden,tipo,instante_ms,uid_tag,recorrido_id,ramal_snapshot,
       codigo_anden_snapshot,anomalia,aplicada
FROM tbl_rfid_recibidas
WHERE entorno='REAL' AND canal='REAL' AND instante_ms>=? AND instante_ms<?
ORDER BY instante_ms,orden
""",
                                    desde.toEpochMilli(),
                                    hasta.toEpochMilli());
                    return Map.of(
                            "version",
                            2,
                            "nombre",
                            "Histórico " + fecha + " · " + franja,
                            "procedencia",
                            "RFID REAL observado "
                                    + desdeIso
                                    + " – "
                                    + hastaIso
                                    + "; duraciones ausentes con valores de arranque: desembarque"
                                    + " 2, abordaje 4, intercambio suma de fases",
                            "horizonte",
                            Math.max(1, Duration.between(desde, hasta).toMinutes()),
                            "umbral",
                            5.0,
                            "puntos",
                            puntos,
                            "viajes",
                            viajes,
                            "cobertura",
                            Map.of(
                                    "recorridos",
                                    viajes.size(),
                                    "eventos",
                                    filas.size(),
                                    "eventosAplicados",
                                    trazabilidad.stream()
                                            .filter(
                                                    f ->
                                                            ((Number) f.get("aplicada")).intValue()
                                                                    == 1)
                                            .count(),
                                    "anomalias",
                                    trazabilidad.stream()
                                            .filter(f -> f.get("anomalia") != null)
                                            .count(),
                                    "duracionesSupuestas",
                                    true),
                            "estadoInicial",
                            estadoInicial,
                            "trazabilidad",
                            trazabilidad);
                });
    }

    private void validarFuente(String entorno, String canal) {
        if (!Set.of("REAL", "PRUEBA").contains(entorno) || canal == null || canal.isBlank())
            throw FalloApi.invalido("Entorno o canal histórico inválido");
        if ("REAL".equals(entorno) && !"REAL".equals(canal))
            throw FalloApi.invalido("El entorno REAL solo admite el canal REAL");
    }

    private Map<String, Object> detalleExterior(
            String fecha, String ruta, String franja, String canal) {
        Map<String, Object> bloque = bloqueExterior(fecha, ruta, franja, canal);
        List<Map<String, Object>> intercambios =
                (List<Map<String, Object>>) bloque.get("intercambiosExteriores");
        double media =
                intercambios.stream()
                        .mapToDouble(x -> ((Number) x.get("duracionSegundos")).doubleValue())
                        .average()
                        .orElse(0);
        Map<String, Object> respuesta = new LinkedHashMap<>();
        respuesta.put("versionContrato", 2);
        respuesta.put("fecha", fecha);
        respuesta.put("titulo", "Observaciones de prueba del " + formatearFechaLegible(fecha));
        respuesta.put("subtitulo", "Escenario compuesto · " + canal + " · intercambio exterior");
        respuesta.put("rutaSeleccionada", ruta);
        respuesta.put("franjaSeleccionada", franja);
        respuesta.put("rutasFiltro", rutasCatalogo());
        respuesta.put("franjasHorarias", franjas());
        respuesta.put(
                "kpis",
                Map.of(
                        ruta == null || ruta.isBlank() ? "ALL" : ruta,
                        Map.of(
                                "viajesCompletados",
                                intercambios.size(),
                                "viajesSubLabel",
                                "Visitas exteriores completas",
                                "esperaPromedio",
                                "No aplica",
                                "retrasoPromedio",
                                "No aplica",
                                "permanencia",
                                "Media " + minutos(media / 60),
                                "pendientes",
                                0)));
        respuesta.put("graficasEspera", List.of());
        respuesta.put(
                "graficasViajes",
                List.of(
                        Map.of(
                                "ruta",
                                "53-C",
                                "valor",
                                intercambios.size(),
                                "valorMax",
                                intercambios.size())));
        respuesta.put(
                "detalleRutas",
                List.of(
                        Map.of(
                                "ruta",
                                "53-C",
                                "viajes",
                                intercambios.size(),
                                "espera",
                                "No aplica",
                                "retraso",
                                "No aplica",
                                "permanencia",
                                minutos(media / 60),
                                "muestrasValidas",
                                intercambios.size())));
        respuesta.put("atencionRutas", List.of());
        respuesta.put(
                "hallazgos",
                List.of(
                        Map.of(
                                "ruta",
                                "53-C",
                                "titulo",
                                "Intercambio exterior",
                                "estado",
                                "disponible",
                                "estadoTexto",
                                intercambios.size() + " pares completos",
                                "metricaTexto",
                                minutos(media / 60),
                                "descripcion",
                                "Duración media entre inicio y fin del intercambio exterior.")));
        respuesta.put("pendientesAlCierre", 0);
        respuesta.put(
                "metodologia", "No se imputan llegadas, abordaje interno ni horarios programados.");
        return respuesta;
    }

    private Map<String, Object> bloqueExterior(
            String fecha, String ruta, String franja, String canal) {
        return SqlBackend.tx(
                con -> {
                    List<Map<String, Object>> filas =
                            SqlBackend.filas(
                                    con,
                                    """
SELECT recorrido_id,ramal_snapshot,uid_tag,id_lector,tipo,instante_ms
FROM tbl_rfid_recibidas
WHERE entorno='PRUEBA' AND canal=? AND aplicada=1 AND recorrido_id IS NOT NULL
  AND date(instante_ms / 1000, 'unixepoch', '-6 hours')=?
  AND tipo IN ('INICIO_INTERCAMBIO_EXTERIOR','FIN_INTERCAMBIO_EXTERIOR')
ORDER BY instante_ms,orden
""",
                                    canal,
                                    fecha);
                    Map<String, List<Map<String, Object>>> grupos = new LinkedHashMap<>();
                    filas.forEach(
                            f ->
                                    grupos.computeIfAbsent(
                                                    String.valueOf(f.get("recorrido_id")),
                                                    k -> new ArrayList<>())
                                            .add(f));
                    List<Map<String, Object>> intercambios = new ArrayList<>();
                    long max = 0;
                    for (var e : grupos.entrySet()) {
                        var v = e.getValue();
                        if (v.size() < 2) continue;
                        Map<String, Object> ini =
                                v.stream()
                                        .filter(
                                                x ->
                                                        "INICIO_INTERCAMBIO_EXTERIOR"
                                                                .equals(x.get("tipo")))
                                        .findFirst()
                                        .orElse(null);
                        Map<String, Object> fin =
                                v.stream()
                                        .filter(
                                                x ->
                                                        "FIN_INTERCAMBIO_EXTERIOR"
                                                                .equals(x.get("tipo")))
                                        .findFirst()
                                        .orElse(null);
                        if (ini == null || fin == null) continue;
                        long base = ((Number) v.getFirst().get("instante_ms")).longValue();
                        long inicio = ((Number) ini.get("instante_ms")).longValue(),
                                cierre = ((Number) fin.get("instante_ms")).longValue();
                        String ramal = String.valueOf(ini.get("ramal_snapshot"));
                        if (!ramal.equals("RUTA_53C")) continue;
                        if (ruta != null
                                && !"ALL".equals(ruta)
                                && !ruta.equals(ramal)
                                && !ruta.equals(legible(ramal))) continue;
                        long desde = Instant.parse(inicio(fecha, franja)).toEpochMilli();
                        long hasta = Instant.parse(fin(fecha, franja)).toEpochMilli();
                        if (cierre <= inicio || cierre < desde || cierre >= hasta) continue;
                        double iniRel = (inicio - base) / 60000.0,
                                finRel = (cierre - base) / 60000.0;
                        max = Math.max(max, cierre - base);
                        intercambios.add(
                                Map.of(
                                        "recorridoId",
                                        e.getKey(),
                                        "ramal",
                                        ini.get("ramal_snapshot"),
                                        "uidTag",
                                        ini.get("uid_tag"),
                                        "idLector",
                                        ini.get("id_lector"),
                                        "sentido",
                                        e.getKey().toString().contains("-REG-") ? "REGRESO" : "IDA",
                                        "inicioRelativoMinutos",
                                        iniRel,
                                        "finRelativoMinutos",
                                        finRel,
                                        "duracionSegundos",
                                        (cierre - inicio) / 1000.0));
                    }
                    Map<String, Object> respuesta = new LinkedHashMap<>();
                    respuesta.put("version", 3);
                    respuesta.put("tipoEscenario", "OBSERVACION_MANUAL_EXTERIOR");
                    respuesta.put("nombre", "53C · observación manual · " + fecha);
                    respuesta.put(
                            "procedencia",
                            "Datos RFID de prueba del canal "
                                    + canal
                                    + "; sin horarios programados ni eventos internos imputados.");
                    respuesta.put("horizonte", Math.max(1, Math.ceil(max / 60000.0) + 1));
                    respuesta.put("umbral", 5.0);
                    respuesta.put("puntos", settings.configuracion().puntos());
                    respuesta.put("viajes", List.of());
                    respuesta.put("estadoInicial", List.of());
                    respuesta.put("intercambiosExteriores", intercambios);
                    respuesta.put(
                            "cobertura",
                            Map.of("recorridos", intercambios.size(), "eventos", filas.size()));
                    respuesta.put("trazabilidad", filas);
                    return respuesta;
                });
    }

    private Map<String, Object> agregar(List<Map<String, Object>> filas) {
        long despachos =
                filas.stream()
                        .mapToLong(f -> ((Number) f.getOrDefault("despachos", 0)).longValue())
                        .sum();
        long incompletos =
                filas.stream()
                        .mapToLong(
                                f ->
                                        ((Number) f.getOrDefault("intervalosIncompletos", 0))
                                                .longValue())
                        .sum();
        double[] espera = mediaPonderada(filas, "esperaEnColaPorRecorrido");
        double[] retraso = mediaPonderada(filas, "permanenciaSistema");
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("despachos", despachos);
        r.put("espera", espera[1] == 0 ? null : espera[0] / espera[1]);
        r.put("retraso", retraso[1] == 0 ? null : retraso[0] / retraso[1]);
        r.put("incompletos", incompletos);
        return r;
    }

    private double[] mediaPonderada(List<Map<String, Object>> filas, String clave) {
        double suma = 0, n = 0;
        for (Map<String, Object> f : filas) {
            Double v = numero(f, clave, "mediaMinutos");
            Number m = (Number) f.getOrDefault("despachos", 0);
            if (v != null && m.longValue() > 0) {
                suma += v * m.longValue();
                n += m.longValue();
            }
        }
        return new double[] {suma, n};
    }

    private List<Map<String, Object>> filtrar(List<Map<String, Object>> filas, String ruta) {
        return "ALL".equals(ruta)
                ? filas
                : filas.stream()
                        .filter(
                                f ->
                                        ruta.equals(f.get("ramal"))
                                                || ruta.equals(
                                                        legible(String.valueOf(f.get("ramal")))))
                        .toList();
    }

    private Map<String, Object> kpis(Map<String, Object> k) {
        return Map.of(
                "viajesCompletados",
                k.get("despachos"),
                "viajesSubLabel",
                "Viajes con salida observada",
                "esperaPromedio",
                k.get("espera") == null ? "Sin muestra" : minutos((Double) k.get("espera")),
                "retrasoPromedio",
                k.get("retraso") == null ? "Sin muestra" : minutos((Double) k.get("retraso")),
                "permanencia",
                "Ver por ruta",
                "pendientes",
                k.get("incompletos"));
    }

    private Map<String, Object> hallazgo(
            String ruta, String titulo, String texto, String evidencia) {
        return Map.of(
                "ruta",
                legible(ruta),
                "titulo",
                titulo,
                "descripcion",
                texto,
                "evidencia",
                evidencia,
                "tipo",
                "observado");
    }

    private Double numero(Map<String, Object> f, String grupo, String clave) {
        Object o = f.get(grupo);
        if (!(o instanceof Map<?, ?> m) || !(m.get(clave) instanceof Number n)) return null;
        return n.doubleValue();
    }

    private double valor(Map<String, Object> f, String grupo) {
        Double n = numero(f, grupo, "mediaMinutos");
        return n == null ? 0 : n;
    }

    private String fase(Map<String, Object> f, String clave) {
        Double n = numero(f, clave, "mediaMinutos");
        return n == null ? "Sin muestra" : minutos(n);
    }

    private long muestras(Map<String, Object> f, String clave) {
        Object o = f.get(clave);
        return o instanceof Map<?, ?> m && m.get("muestras") instanceof Number n
                ? n.longValue()
                : 0;
    }

    private List<Map<String, String>> rutasCatalogo() {
        List<Map<String, String>> r = new ArrayList<>();
        r.add(Map.of("value", "ALL", "label", "Todas las rutas"));
        for (Ramal ramal : Ramal.values())
            r.add(Map.of("value", ramal.name(), "label", "Ruta " + ramal.getCodigo()));
        return r;
    }

    private List<Map<String, String>> franjas() {
        return List.of(
                Map.of("value", "COMPLETA", "label", "Jornada completa (05:00 - 21:00)"),
                Map.of("value", "PICO_AM", "label", "Pico matutino (06:00 - 09:00)"),
                Map.of("value", "VALLE", "label", "Franja valle (09:00 - 16:00)"),
                Map.of("value", "PICO_PM", "label", "Pico vespertino (16:00 - 19:00)"));
    }

    private String inicio(String fecha, String franja) {
        return limite(fecha, franja, true).toInstant().toString();
    }

    private String fin(String fecha, String franja) {
        return limite(fecha, franja, false).toInstant().toString();
    }

    private ZonedDateTime limite(String fecha, String franja, boolean inicio) {
        LocalDate d = LocalDate.parse(fecha);
        int h =
                inicio
                        ? switch (franja) {
                            case "PICO_AM" -> 6;
                            case "VALLE" -> 9;
                            case "PICO_PM" -> 16;
                            default -> 5;
                        }
                        : switch (franja) {
                            case "PICO_AM" -> 9;
                            case "VALLE" -> 16;
                            case "PICO_PM" -> 19;
                            default -> 21;
                        };
        return d.atTime(h, 0).atZone(ZONA);
    }

    private LocalDate[] rangoOpcional(String desde, String hasta) {
        return new LocalDate[] {
            desde == null || desde.isBlank() ? null : LocalDate.parse(desde),
            hasta == null || hasta.isBlank() ? null : LocalDate.parse(hasta)
        };
    }

    private void validarFecha(String f) {
        try {
            LocalDate.parse(f);
        } catch (Exception e) {
            throw FalloApi.invalido("Fecha debe tener formato YYYY-MM-DD");
        }
    }

    private double relativo(long ms, Instant desde) {
        return Math.max(0, (ms - desde.toEpochMilli()) / 60000.0);
    }

    private double duracion(List<Map<String, Object>> eventos, String fase, double defecto) {
        List<Long> inicios =
                eventos.stream()
                        .filter(
                                e ->
                                        "INICIO_SERVICIO".equals(e.get("tipo"))
                                                && fase.equals(e.get("fase")))
                        .map(e -> ((Number) e.get("instante_ms")).longValue())
                        .toList();
        List<Long> fines =
                eventos.stream()
                        .filter(
                                e ->
                                        "FIN_SERVICIO".equals(e.get("tipo"))
                                                && fase.equals(e.get("fase")))
                        .map(e -> ((Number) e.get("instante_ms")).longValue())
                        .toList();
        return !inicios.isEmpty() && !fines.isEmpty() && fines.getFirst() > inicios.getFirst()
                ? (fines.getFirst() - inicios.getFirst()) / 60000.0
                : defecto;
    }

    private String minutos(double n) {
        return String.format(Locale.forLanguageTag("es-SV"), "%.1f min", n);
    }

    private String legible(String r) {
        return r == null ? "Sin ruta" : r.replace("RUTA_53", "53-");
    }

    private String formatearFechaLegible(String f) {
        LocalDate d = LocalDate.parse(f);
        return d.getDayOfMonth()
                + " "
                + d.getMonth()
                        .getDisplayName(
                                java.time.format.TextStyle.SHORT, Locale.forLanguageTag("es"))
                + " "
                + d.getYear();
    }

    private String calidad(String eventos, long anomalias, long viajes) {
        return calidad(Long.parseLong(eventos), anomalias, viajes);
    }

    private String calidad(long eventos, long anomalias, long viajes) {
        return viajes == 0 || eventos == 0
                ? "insuficiente"
                : anomalias == 0 ? "suficiente" : "parcial";
    }

    private String textoCalidad(String c) {
        return switch (c) {
            case "suficiente" -> "Datos suficientes";
            case "parcial" -> "Datos parciales";
            default -> "Sin muestras para algunos indicadores";
        };
    }

    private String cobertura(List<Map<String, Object>> registros) {
        return registros.isEmpty() ? "Sin jornadas" : "Calculada por eventos aplicados";
    }
}
