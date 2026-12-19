package com.sotransco.telemetria.monitoreo.sqlite;

import com.sotransco.telemetria.infraestructura.sqlite.CatalogoAndenes;
import com.sotransco.telemetria.infraestructura.sqlite.ConexionSQLite;
import com.sotransco.telemetria.infraestructura.sqlite.EsquemaBackend;
import com.sotransco.telemetria.infraestructura.sqlite.SqlBackend;

import org.springframework.stereotype.Repository;

import java.sql.*;
import java.time.LocalDateTime;
import java.util.*;

@Repository
public class PanelTelemetriaDAO {
    public record Bus(String id, String placa, String ramal) {}

    public record Bahia(
            String idAnden,
            int ocupacion,
            boolean observado,
            List<Bus> autobuses,
            Integer idLector,
            String grupo,
            int capacidad,
            Long ultimaLectura,
            long vigenciaMs) {
        public Bahia(String idAnden, int ocupacion, boolean observado, List<Bus> autobuses) {
            this(idAnden, ocupacion, observado, autobuses, null, null, 1, null, 0);
        }
    }

    public record Lectura(
            long idRegistro,
            String timestamp,
            String uidTag,
            int idLector,
            String eventoLogico,
            double tiempoSimulacion) {}

    public record Panel(
            double tiempoActual,
            double tasaLambda,
            double tasaMu,
            List<Bahia> ocupacionAndenes,
            List<Lectura> ultimasLecturas,
            String estadoMotor,
            String sesionId,
            List<Map<String, Object>> rutas,
            List<Map<String, Object>> metricasBahias,
            Map<String, Object> intercambioExterior) {
        public Panel(
                double tiempoActual,
                double tasaLambda,
                double tasaMu,
                List<Bahia> ocupacionAndenes,
                List<Lectura> ultimasLecturas,
                String estadoMotor,
                String sesionId) {
            this(
                    tiempoActual,
                    tasaLambda,
                    tasaMu,
                    ocupacionAndenes,
                    ultimasLecturas,
                    estadoMotor,
                    sesionId,
                    List.of(),
                    List.of(),
                    Map.of());
        }

        public Panel(
                double tiempoActual,
                double tasaLambda,
                double tasaMu,
                List<Bahia> ocupacionAndenes,
                List<Lectura> ultimasLecturas,
                String estadoMotor,
                String sesionId,
                List<Map<String, Object>> rutas,
                List<Map<String, Object>> metricasBahias) {
            this(
                    tiempoActual,
                    tasaLambda,
                    tasaMu,
                    ocupacionAndenes,
                    ultimasLecturas,
                    estadoMotor,
                    sesionId,
                    rutas,
                    metricasBahias,
                    Map.of());
        }
    }

    public PanelTelemetriaDAO(TelemetriaDAO catalogo, EsquemaBackend esquema) {
        // La dependencia garantiza que las tablas y catálogos originales ya existen.
        try (var con = ConexionSQLite.obtenerConexion();
                var st = con.createStatement()) {
            st.execute(
                    """
                    CREATE TABLE IF NOT EXISTS tbl_simulacion_lecturas (
                        id_registro INTEGER PRIMARY KEY AUTOINCREMENT,
                        sesion_id TEXT NOT NULL,
                        timestamp TEXT NOT NULL,
                        uid_tag TEXT NOT NULL,
                        id_lector INTEGER NOT NULL,
                        evento_logico TEXT NOT NULL,
                        tiempo_simulacion REAL NOT NULL,
                        es_simulado INTEGER NOT NULL DEFAULT 1 CHECK(es_simulado = 1)
                    )
                    """);
            st.execute(
                    "CREATE INDEX IF NOT EXISTS idx_sim_sesion ON"
                            + " tbl_simulacion_lecturas(sesion_id, id_registro)");
            asegurarColumna(con, "ubicacion_simulada");
            asegurarColumna(con, "estado_simulado");
            asegurarColumna(con, "bus_id_interno");
            asegurarColumna(con, "anden_id_interno");
            asegurarColumna(con, "ramal_snapshot");
            asegurarColumna(con, "placa_snapshot");
            SqlBackend.columna(
                    con,
                    "tbl_simulacion_lecturas",
                    "version_contrato",
                    "INTEGER NOT NULL DEFAULT 0");
            st.execute(
                    """
UPDATE tbl_simulacion_lecturas SET
bus_id_interno=(SELECT id_interno FROM tbl_autobuses a WHERE a.uid_tag=tbl_simulacion_lecturas.uid_tag),
ramal_snapshot=(SELECT ramal FROM tbl_autobuses a WHERE a.uid_tag=tbl_simulacion_lecturas.uid_tag),
placa_snapshot=(SELECT placa FROM tbl_autobuses a WHERE a.uid_tag=tbl_simulacion_lecturas.uid_tag)
WHERE bus_id_interno IS NULL
""");
        } catch (SQLException ex) {
            throw new IllegalStateException("No se pudo iniciar el historial simulado", ex);
        }
    }

    private void asegurarColumna(Connection con, String columna) throws SQLException {
        boolean existe = false;
        try (var st = con.createStatement();
                var rs = st.executeQuery("PRAGMA table_info(tbl_simulacion_lecturas)")) {
            while (rs.next()) if (columna.equals(rs.getString("name"))) existe = true;
        }
        if (!existe) {
            try (var st = con.createStatement()) {
                st.execute("ALTER TABLE tbl_simulacion_lecturas ADD COLUMN " + columna + " TEXT");
            }
        }
    }

    public record EscrituraSimulada(
            String idBus,
            String idAnden,
            String evento,
            Double minutoEvento,
            String ubicacion,
            String estado) {
        public EscrituraSimulada(String idBus, String idAnden, String evento) {
            this(idBus, idAnden, evento, null, null, null);
        }
    }

    public void guardarSimulada(
            String sesion, String idBus, String idAnden, String evento, double minuto) {
        guardarLoteSimulado(sesion, List.of(new EscrituraSimulada(idBus, idAnden, evento)), minuto);
    }

    /** Una transacción incluye la salida y las asignaciones automáticas que provoca. */
    public void guardarLoteSimulado(
            String sesion, List<EscrituraSimulada> lecturas, double minuto) {
        if (sesion == null || sesion.isBlank() || !Double.isFinite(minuto) || minuto < 0)
            throw new IllegalArgumentException("Sesión o tiempo simulado inválido");
        String consulta =
                """
SELECT a.uid_tag,a.ramal,a.placa,a.id_interno bus_interno,m.id_interno anden_interno,m.id_lector
FROM tbl_autobuses a JOIN tbl_mapeo_andenes m ON m.id_anden=? WHERE a.id=?
""";
        String insercion =
                """
INSERT INTO tbl_simulacion_lecturas
    (sesion_id,timestamp,uid_tag,id_lector,evento_logico,tiempo_simulacion,ubicacion_simulada,estado_simulado,bus_id_interno,anden_id_interno,ramal_snapshot,placa_snapshot,version_contrato)
VALUES (?,?,?,?,?,?,?,?,?,?,?,?,1)
""";
        try (var con = ConexionSQLite.obtenerConexion()) {
            con.setAutoCommit(false);
            try (var buscar = con.prepareStatement(consulta);
                    var guardar = con.prepareStatement(insercion)) {
                String ahora = LocalDateTime.now().toString();
                for (var lectura : lecturas) {
                    double instante =
                            lectura.minutoEvento() == null ? minuto : lectura.minutoEvento();
                    if (!Double.isFinite(instante) || instante < 0 || instante > minuto)
                        throw new IllegalArgumentException("Instante de hito inválido");
                    buscar.setString(1, lectura.idAnden());
                    buscar.setString(2, lectura.idBus());
                    try (var rs = buscar.executeQuery()) {
                        if (!rs.next())
                            throw new IllegalArgumentException("Autobús o andén inexistente");
                        CatalogoAndenes.validar(rs.getString("ramal"), rs.getInt("id_lector"));
                        guardar.setString(1, sesion);
                        guardar.setString(2, ahora);
                        guardar.setString(3, rs.getString("uid_tag"));
                        guardar.setInt(4, rs.getInt("id_lector"));
                        guardar.setString(5, lectura.evento());
                        guardar.setDouble(6, instante);
                        guardar.setString(7, lectura.ubicacion());
                        guardar.setString(8, lectura.estado());
                        guardar.setString(9, rs.getString("bus_interno"));
                        guardar.setString(10, rs.getString("anden_interno"));
                        guardar.setString(11, rs.getString("ramal"));
                        guardar.setString(12, rs.getString("placa"));
                        guardar.executeUpdate();
                    }
                }
                con.commit();
            } catch (SQLException | RuntimeException ex) {
                try {
                    con.rollback();
                } catch (SQLException rollback) {
                    ex.addSuppressed(rollback);
                }
                throw ex;
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("No se guardó el lote simulado", ex);
        }
    }

    public Panel leer(
            String sesion,
            double reloj,
            double ventana,
            String llegada,
            String salida,
            String estado) {
        boolean simulado = sesion != null;
        if (!Double.isFinite(ventana) || ventana <= 0)
            throw new IllegalArgumentException("Ventana inválida");
        String tabla = simulado ? "tbl_simulacion_lecturas" : "tbl_bitacora_telemetria";
        String filtro = simulado ? "sesion_id = ?" : "es_simulado = 0";
        double duracion = simulado ? Math.min(ventana, reloj) : ventana;
        String ventanaSql =
                simulado
                        ? "tiempo_simulacion BETWEEN ? AND ?"
                        : "julianday(timestamp) BETWEEN julianday(?) AND julianday(?)";
        LocalDateTime hasta = LocalDateTime.now();
        try (var con = ConexionSQLite.obtenerConexion()) {
            con.setAutoCommit(false); // Una instantánea para tasas, lecturas y ocupación.
            double[] tasas = new double[2];
            if (duracion > 0) {
                String sql =
                        "SELECT SUM(CASE WHEN evento_logico = ? THEN 1 ELSE 0 END), "
                                + "SUM(CASE WHEN evento_logico = ? THEN 1 ELSE 0 END) FROM "
                                + tabla
                                + " WHERE "
                                + filtro
                                + " AND "
                                + ventanaSql;
                try (var ps = con.prepareStatement(sql)) {
                    int p = 1;
                    ps.setString(p++, llegada);
                    ps.setString(p++, salida);
                    if (simulado) ps.setString(p++, sesion);
                    if (simulado) {
                        ps.setDouble(p++, Math.max(0, reloj - ventana));
                        ps.setDouble(p, reloj);
                    } else {
                        ps.setString(
                                p++,
                                hasta.minusNanos((long) (ventana * 60_000_000_000L)).toString());
                        ps.setString(p, hasta.toString());
                    }
                    try (var rs = ps.executeQuery()) {
                        if (rs.next()) {
                            tasas[0] = rs.getLong(1) / duracion;
                            tasas[1] = rs.getLong(2) / duracion;
                        }
                    }
                }
            }
            List<Lectura> lecturas = new ArrayList<>();
            try (var ps =
                    con.prepareStatement(
                            "SELECT * FROM "
                                    + tabla
                                    + " WHERE "
                                    + filtro
                                    + " ORDER BY timestamp DESC, id_registro DESC LIMIT 20")) {
                if (simulado) ps.setString(1, sesion);
                try (var rs = ps.executeQuery()) {
                    while (rs.next())
                        lecturas.add(
                                new Lectura(
                                        rs.getLong("id_registro"),
                                        rs.getString("timestamp"),
                                        rs.getString("uid_tag"),
                                        rs.getInt("id_lector"),
                                        rs.getString("evento_logico"),
                                        rs.getDouble("tiempo_simulacion")));
                }
            }
            Map<Integer, List<Bus>> ocupados = new HashMap<>();
            Set<Integer> observados = new HashSet<>();
            // Último evento de ocupación por UID: evita contar un bus en dos andenes.
            String sql =
                    "WITH eventos AS (SELECT *, ROW_NUMBER() OVER (PARTITION BY uid_tag ORDER BY"
                            + " timestamp DESC, id_registro DESC) rn FROM "
                            + tabla
                            + " WHERE "
                            + filtro
                            + " AND evento_logico IN"
                            + " ('ASIGNACION_ANDEN','LLEGADA_A_BAHIA','DESPACHO','SALIDA_DE_ANDEN'))"
                            + " SELECT e.*, a.id bus_id, COALESCE(e.placa_snapshot,a.placa) placa,"
                            + " COALESCE(e.ramal_snapshot,a.ramal) ramal FROM eventos e LEFT JOIN"
                            + " tbl_autobuses a ON a.id_interno=e.bus_id_interno OR"
                            + " (e.bus_id_interno IS NULL AND a.uid_tag=e.uid_tag) ORDER BY e.rn";
            try (var ps = con.prepareStatement(sql)) {
                if (simulado) ps.setString(1, sesion);
                try (var rs = ps.executeQuery()) {
                    while (rs.next()) {
                        int lector = rs.getInt("id_lector");
                        observados.add(lector);
                        String evento = rs.getString("evento_logico");
                        if (rs.getInt("rn") == 1
                                && (evento.equals("ASIGNACION_ANDEN")
                                        || evento.equals("LLEGADA_A_BAHIA"))) {
                            String id = rs.getString("bus_id");
                            ocupados.computeIfAbsent(lector, k -> new ArrayList<>())
                                    .add(
                                            new Bus(
                                                    id == null ? rs.getString("uid_tag") : id,
                                                    rs.getString("placa"),
                                                    rs.getString("ramal")));
                        }
                    }
                }
            }
            List<Bahia> bahias = new ArrayList<>();
            try (var ps =
                            con.prepareStatement(
                                    "SELECT id_anden,id_lector FROM tbl_mapeo_andenes ORDER BY"
                                            + " id_anden");
                    var rs = ps.executeQuery()) {
                while (rs.next()) {
                    int lector = rs.getInt("id_lector");
                    List<Bus> buses = List.copyOf(ocupados.getOrDefault(lector, List.of()));
                    bahias.add(
                            new Bahia(
                                    rs.getString("id_anden"),
                                    buses.size(),
                                    observados.contains(lector),
                                    buses));
                }
            }
            con.commit();
            return new Panel(
                    simulado ? reloj : 0,
                    tasas[0],
                    tasas[1],
                    List.copyOf(bahias),
                    List.copyOf(lecturas),
                    estado,
                    sesion);
        } catch (SQLException ex) {
            throw new IllegalStateException("No se pudo consultar el panel de telemetría", ex);
        }
    }
}
