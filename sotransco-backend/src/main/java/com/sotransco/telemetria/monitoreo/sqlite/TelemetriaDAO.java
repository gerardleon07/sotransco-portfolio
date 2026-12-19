package com.sotransco.telemetria.monitoreo.sqlite;

import com.sotransco.telemetria.infraestructura.sqlite.CatalogoAndenes;
import com.sotransco.telemetria.infraestructura.sqlite.ConexionSQLite;
import com.sotransco.telemetria.metricas.dominio.EstadisticasDescriptivas;
import com.sotransco.telemetria.operacion.dominio.Autobus;
import com.sotransco.telemetria.operacion.dominio.EstadoOperativo;
import com.sotransco.telemetria.operacion.dominio.Ramal;
import com.sotransco.telemetria.rfid.dominio.EventoRFID;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;

public final class TelemetriaDAO {
    public record AutobusCatalogo(
            String id, String placa, String ramal, String idInterno, String nombre) {
        public AutobusCatalogo(String id, String placa, String ramal) {
            this(id, placa, ramal, null, id);
        }
    }

    public record AndenCatalogo(
            String idAnden,
            int idLector,
            String idInterno,
            String nombre,
            String grupo,
            int capacidad) {
        public AndenCatalogo(String idAnden, int idLector) {
            this(idAnden, idLector, null, idAnden, null, 1);
        }
    }

    public List<AutobusCatalogo> listarAutobuses() {
        String sql =
                "SELECT id, placa, ramal, id_interno, nombre_visible FROM tbl_autobuses WHERE"
                        + " activo=1 ORDER BY id";

        try (Connection con = ConexionSQLite.obtenerConexion();
                PreparedStatement ps = con.prepareStatement(sql);
                ResultSet rs = ps.executeQuery()) {

            List<AutobusCatalogo> resultado = new ArrayList<>();
            while (rs.next()) {
                resultado.add(
                        new AutobusCatalogo(
                                rs.getString("id"),
                                rs.getString("placa"),
                                rs.getString("ramal"),
                                rs.getString("id_interno"),
                                rs.getString("nombre_visible")));
            }
            return List.copyOf(resultado);
        } catch (SQLException ex) {
            throw new IllegalStateException("No se pudo consultar el catálogo de autobuses.", ex);
        }
    }

    public List<AndenCatalogo> listarAndenes() {
        String sql =
                """
SELECT id_anden, id_lector, id_interno, nombre_visible, grupo, capacidad
FROM tbl_mapeo_andenes
WHERE activo=1 AND lector_id_interno IN (SELECT id_interno FROM tbl_lectores WHERE activo=1)
ORDER BY id_anden
""";

        try (Connection con = ConexionSQLite.obtenerConexion();
                PreparedStatement ps = con.prepareStatement(sql);
                ResultSet rs = ps.executeQuery()) {

            List<AndenCatalogo> resultado = new ArrayList<>();
            while (rs.next()) {
                resultado.add(
                        new AndenCatalogo(
                                rs.getString("id_anden"),
                                rs.getInt("id_lector"),
                                rs.getString("id_interno"),
                                rs.getString("nombre_visible"),
                                rs.getString("grupo"),
                                rs.getInt("capacidad")));
            }
            return List.copyOf(resultado);
        } catch (SQLException ex) {
            throw new IllegalStateException("No se pudo consultar el catálogo de andenes.", ex);
        }
    }

    public void inicializarTablas() {
        try (Connection con = ConexionSQLite.obtenerConexion();
                Statement st = con.createStatement()) {
            st.execute(
                    """
                    CREATE TABLE IF NOT EXISTS tbl_autobuses (
                        id TEXT PRIMARY KEY,
                        placa TEXT NOT NULL,
                        ramal TEXT NOT NULL,
                        estado TEXT NOT NULL,
                        uid_tag TEXT NOT NULL UNIQUE,
                        capacidad INTEGER NOT NULL
                    )
                    """);
            st.execute(
                    """
                    CREATE TABLE IF NOT EXISTS tbl_bitacora_telemetria (
                        id_registro INTEGER PRIMARY KEY AUTOINCREMENT,
                        timestamp TEXT NOT NULL,
                        uid_tag TEXT NOT NULL,
                        id_lector INTEGER NOT NULL,
                        evento_logico TEXT NOT NULL,
                        tiempo_simulacion REAL NOT NULL,
                        observacion_anomalia TEXT,
                        valor_metrico REAL,
                        es_simulado INTEGER NOT NULL DEFAULT 0 CHECK(es_simulado IN (0, 1))

                    )
                    """);
            st.execute(
                    "CREATE INDEX IF NOT EXISTS idx_bitacora_timestamp_desc ON"
                            + " tbl_bitacora_telemetria(es_simulado, timestamp DESC, id_registro"
                            + " DESC)");

            st.execute(
                    """
                    CREATE TABLE IF NOT EXISTS tbl_mapeo_andenes (
                        id_anden TEXT PRIMARY KEY,
                        id_lector INTEGER NOT NULL CHECK (id_lector BETWEEN 1 AND 8)
                    )
                    """);
            st.execute(
                    """
    CREATE TABLE IF NOT EXISTS usuarios (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        username TEXT NOT NULL UNIQUE,
        password_hash TEXT NOT NULL,
        nombre TEXT NOT NULL,
        rol TEXT NOT NULL CHECK(rol IN ('ROLE_ADMIN', 'ROLE_CONDUCTOR', 'ROLE_DUENO')),
        entidadId INTEGER DEFAULT NULL
    );
""");
        } catch (SQLException ex) {
            throw new RuntimeException("No se pudieron inicializar las tablas SQLite.", ex);
        }
    }

    /** Recupera únicamente las veinte filas más recientes para el dashboard. */
    public List<LecturaTelemetria> obtenerUltimasLecturas() {
        String sql =
                "SELECT id_registro, timestamp, uid_tag, id_lector, evento_logico, "
                        + "tiempo_simulacion, observacion_anomalia, valor_metrico "
                        + "FROM tbl_bitacora_telemetria "
                        + "WHERE es_simulado = 0 "
                        + "ORDER BY timestamp DESC, id_registro DESC LIMIT 20";
        try (Connection con = ConexionSQLite.obtenerConexion();
                PreparedStatement ps = con.prepareStatement(sql);
                ResultSet rs = ps.executeQuery()) {
            List<LecturaTelemetria> lecturas = new ArrayList<>(20);
            while (rs.next()) {
                double valorMetrico = rs.getDouble("valor_metrico");
                Double metrica = rs.wasNull() ? null : valorMetrico;
                lecturas.add(
                        new LecturaTelemetria(
                                rs.getLong("id_registro"),
                                rs.getString("timestamp"),
                                rs.getString("uid_tag"),
                                rs.getInt("id_lector"),
                                rs.getString("evento_logico"),
                                rs.getDouble("tiempo_simulacion"),
                                rs.getString("observacion_anomalia"),
                                metrica));
            }
            return List.copyOf(lecturas);
        } catch (SQLException ex) {
            throw new RuntimeException("No se pudieron consultar las lecturas recientes.", ex);
        }
    }

    /** Compatibilidad: el catálogo ya no se sobrescribe con propiedades en cada arranque. */
    @Deprecated
    public void configurarMapeoAndenes(Map<String, Integer> mapeos) {
        CatalogoAndenes.migrar();
    }

    /**
     * Resuelve autobús y andén, y registra la lectura en una sola tarea del consumidor serializado.
     */
    public void registrarLectura(
            String idAutobus,
            String idAnden,
            long timestampEpochMillis,
            String eventoLogico,
            double tiempoSimulacion) {
        String lookup =
                "SELECT a.uid_tag, a.ramal, m.id_lector FROM tbl_autobuses a "
                        + "JOIN tbl_mapeo_andenes m ON m.id_anden = ? WHERE a.id = ?";
        String insert =
                """
                INSERT INTO tbl_bitacora_telemetria
                    (timestamp, uid_tag, id_lector, evento_logico,
                     tiempo_simulacion, observacion_anomalia,
                     valor_metrico, es_simulado)
                VALUES (?, ?, ?, ?, ?, NULL, NULL, 0)
                """;

        try (Connection con = ConexionSQLite.obtenerConexion();
                PreparedStatement consulta = con.prepareStatement(lookup)) {
            consulta.setString(1, idAnden);
            consulta.setString(2, idAutobus);
            String uidTag;
            int idLector;
            try (ResultSet rs = consulta.executeQuery()) {
                if (!rs.next()) {
                    throw new IllegalArgumentException(
                            "No existe el autobús o el mapeo RFID del andén indicado.");
                }
                uidTag = rs.getString("uid_tag");
                idLector = rs.getInt("id_lector");
                CatalogoAndenes.validar(rs.getString("ramal"), idLector);
            }

            LocalDateTime timestamp =
                    LocalDateTime.ofInstant(
                            Instant.ofEpochMilli(timestampEpochMillis), ZoneId.systemDefault());
            EventoRFID evento = new EventoRFID(uidTag, idLector, timestamp);
            try (PreparedStatement escritura = con.prepareStatement(insert)) {
                escritura.setString(1, evento.timestamp().toString());
                escritura.setString(2, evento.uidTag());
                escritura.setInt(3, evento.idLector());
                escritura.setString(4, eventoLogico);
                escritura.setDouble(5, tiempoSimulacion);
                escritura.executeUpdate();
            }
        } catch (SQLException ex) {
            throw new RuntimeException("No se pudo registrar la lectura RFID.", ex);
        }
    }

    /** Devuelve el minuto más reciente registrado en la bitácora del simulador. */
    public double obtenerTiempoSimulacionActual() {
        String sql = "SELECT COALESCE(MAX(tiempo_simulacion), 0) FROM tbl_bitacora_telemetria";
        try (Connection con = ConexionSQLite.obtenerConexion();
                PreparedStatement ps = con.prepareStatement(sql);
                ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getDouble(1) : 0.0;
        } catch (SQLException ex) {
            throw new RuntimeException("No se pudo consultar el minuto actual de simulación.", ex);
        }
    }

    public void registrarPasoBitacora(
            EventoRFID evento,
            String eventoLogico,
            double tiempoSimulacion,
            String anomalia,
            Double valorMetrico) {

        registrarPasoBitacora(
                evento, eventoLogico, tiempoSimulacion, anomalia, valorMetrico, false);
    }

    public void registrarPasoBitacora(
            EventoRFID evento,
            String eventoLogico,
            double tiempoSimulacion,
            String anomalia,
            Double valorMetrico,
            boolean simulado) {

        if (evento == null || eventoLogico == null || eventoLogico.isBlank()) {
            throw new IllegalArgumentException("Evento RFID y evento lógico obligatorios.");
        }
        if (!Double.isFinite(tiempoSimulacion) || tiempoSimulacion < 0) {
            throw new IllegalArgumentException("Tiempo de simulación inválido.");
        }
        if (valorMetrico != null && !Double.isFinite(valorMetrico)) {
            throw new IllegalArgumentException("Valor métrico inválido.");
        }

        String sql =
                """
                INSERT INTO tbl_bitacora_telemetria
                    (timestamp, uid_tag, id_lector, evento_logico,
                     tiempo_simulacion, observacion_anomalia,
                     valor_metrico, es_simulado)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """;

        try (Connection conn = ConexionSQLite.obtenerConexion();
                PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, evento.timestamp().toString());
            ps.setString(2, evento.uidTag());
            ps.setInt(3, evento.idLector());
            ps.setString(4, eventoLogico);
            ps.setDouble(5, tiempoSimulacion);
            ps.setString(6, anomalia);

            if (valorMetrico == null) {
                ps.setNull(7, java.sql.Types.REAL);
            } else {
                ps.setDouble(7, valorMetrico);
            }

            ps.setInt(8, simulado ? 1 : 0);

            if (ps.executeUpdate() != 1) {
                throw new SQLException("No se insertó exactamente una lectura.");
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("No se pudo guardar la lectura de telemetría.", ex);
        }
    }

    public EstadisticasDescriptivas obtenerEstadisticasEvento(
            String eventoLogico, double tiempoDesde, double tiempoHasta) {
        String sql =
                "SELECT COUNT(*), COALESCE(SUM(tiempo_simulacion),0),"
                        + " COALESCE(SUM(tiempo_simulacion*tiempo_simulacion),0) FROM"
                        + " tbl_bitacora_telemetria WHERE es_simulado = 0 AND evento_logico = ? AND"
                        + " tiempo_simulacion BETWEEN ? AND ?";
        try (Connection conn = ConexionSQLite.obtenerConexion();
                PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, eventoLogico);
            pstmt.setDouble(2, tiempoDesde);
            pstmt.setDouble(3, tiempoHasta);
            try (ResultSet rs = pstmt.executeQuery()) {
                if (rs.next()) {
                    return new EstadisticasDescriptivas(
                            rs.getLong(1), rs.getDouble(2), rs.getDouble(3));
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return new EstadisticasDescriptivas(0, 0, 0);
    }

    public EstadisticasDescriptivas obtenerEstadisticasValorMetrico(
            String eventoLogico, double tiempoDesde, double tiempoHasta) {
        String sql =
                "SELECT COUNT(valor_metrico), COALESCE(SUM(valor_metrico),0),"
                    + " COALESCE(SUM(valor_metrico*valor_metrico),0) FROM tbl_bitacora_telemetria"
                    + " WHERE es_simulado = 0 AND evento_logico = ? AND valor_metrico IS NOT NULL"
                    + " AND tiempo_simulacion BETWEEN ? AND ?";
        try (Connection conn = ConexionSQLite.obtenerConexion();
                PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, eventoLogico);
            pstmt.setDouble(2, tiempoDesde);
            pstmt.setDouble(3, tiempoHasta);
            try (ResultSet rs = pstmt.executeQuery()) {
                if (rs.next()) {
                    return new EstadisticasDescriptivas(
                            rs.getLong(1), rs.getDouble(2), rs.getDouble(3));
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return new EstadisticasDescriptivas(0, 0, 0);
    }

    public void actualizarEstadoAutobus(String idBus, String nuevoEstado) {
        var sql = "UPDATE tbl_autobuses SET estado = ? WHERE id = ?";
        try (Connection con = ConexionSQLite.obtenerConexion();
                PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, nuevoEstado);
            ps.setString(2, idBus);
            ps.executeUpdate();
        } catch (SQLException ex) {
            throw new RuntimeException("No se pudo actualizar el estado del autobús.", ex);
        }
    }

    public Optional<Autobus> buscarAutobusPorUID(String uidTag) {
        var sql =
                "SELECT id, placa, ramal, estado, capacidad FROM tbl_autobuses WHERE uid_tag = ?"
                        + " AND activo=1";
        try (Connection con = ConexionSQLite.obtenerConexion();
                PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, uidTag);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return Optional.empty();
                var autobus =
                        new Autobus(
                                rs.getString("id"),
                                rs.getString("placa"),
                                Ramal.valueOf(rs.getString("ramal")),
                                rs.getInt("capacidad"));
                autobus.setEstado(EstadoOperativo.valueOf(rs.getString("estado")));
                return Optional.of(autobus);
            }
        } catch (SQLException ex) {
            throw new RuntimeException("No se pudo buscar el autobús por UID.", ex);
        }
    }

    /** Busca una unidad por su identificador interno para asociarla a eventos del simulador. */
    public Optional<Autobus> buscarAutobusPorId(String idAutobus) {
        String sql =
                "SELECT id, placa, ramal, estado, capacidad FROM tbl_autobuses WHERE id = ? AND"
                        + " activo=1";
        try (Connection con = ConexionSQLite.obtenerConexion();
                PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, idAutobus);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return Optional.empty();
                Autobus autobus =
                        new Autobus(
                                rs.getString("id"),
                                rs.getString("placa"),
                                Ramal.valueOf(rs.getString("ramal")),
                                rs.getInt("capacidad"));
                autobus.setEstado(EstadoOperativo.valueOf(rs.getString("estado")));
                return Optional.of(autobus);
            }
        } catch (SQLException ex) {
            throw new RuntimeException("No se pudo buscar el autobús por ID.", ex);
        }
    }

    /** Devuelve el lector RFID configurado para el identificador de andén recibido. */
    public OptionalInt buscarIdLectorPorAnden(String idAnden) {
        String sql =
                "SELECT id_lector FROM tbl_mapeo_andenes WHERE id_anden = ? AND activo=1 AND"
                    + " lector_id_interno IN (SELECT id_interno FROM tbl_lectores WHERE activo=1)";
        try (Connection con = ConexionSQLite.obtenerConexion();
                PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, idAnden);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? OptionalInt.of(rs.getInt("id_lector")) : OptionalInt.empty();
            }
        } catch (SQLException ex) {
            throw new RuntimeException("No se pudo resolver el lector RFID del andén.", ex);
        }
    }
}
