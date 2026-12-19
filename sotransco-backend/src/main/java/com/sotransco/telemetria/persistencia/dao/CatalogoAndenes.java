package com.sotransco.telemetria.persistencia.dao;

import com.sotransco.telemetria.persistencia.ConexionSQLite;

import java.sql.*;
import java.util.*;

/** Migración única del catálogo. No modifica las bitácoras. */
public final class CatalogoAndenes {
    private CatalogoAndenes() {}

    public static final Map<String, Integer> INICIAL =
            Map.of(
                    "2A", 1, "2B", 2, "53A", 3, "53D-I", 4, "53D-D", 5, "53J", 6, "EXT-IDA", 7,
                    "EXT-REG", 8);

    public static void migrar() {
        try (Connection con = ConexionSQLite.obtenerConexion()) {
            con.setAutoCommit(false);
            try (Statement st = con.createStatement()) {
                st.execute(
                        "CREATE TABLE IF NOT EXISTS tbl_migraciones_catalogo (version TEXT PRIMARY"
                            + " KEY)");
                try (ResultSet rs =
                        st.executeQuery(
                                "SELECT 1 FROM tbl_migraciones_catalogo WHERE"
                                    + " version='andenes-v1'")) {
                    if (rs.next()) {
                        con.commit();
                        return;
                    }
                }
                // Guarda el catálogo anterior para auditoría; las lecturas conservan su lector.
                st.execute(
                        "CREATE TABLE IF NOT EXISTS tbl_mapeo_andenes_respaldo_v1 AS SELECT * FROM"
                            + " tbl_mapeo_andenes");
                renombrar(con, "53C", "EXT-IDA", 7);
                renombrar(con, "53K", "EXT-REG", 8);
                for (var entrada : INICIAL.entrySet()) {
                    try (PreparedStatement ps =
                            con.prepareStatement(
                                    "SELECT id_anden,id_lector FROM tbl_mapeo_andenes WHERE"
                                        + " id_anden=? OR id_lector=?")) {
                        ps.setString(1, entrada.getKey());
                        ps.setInt(2, entrada.getValue());
                        try (ResultSet rs = ps.executeQuery()) {
                            while (rs.next()) {
                                if (!entrada.getKey().equals(rs.getString(1))
                                        || entrada.getValue() != rs.getInt(2))
                                    throw new IllegalStateException(
                                            "Conflicto de catálogo para "
                                                    + entrada.getKey()
                                                    + ". No se cambió el catálogo; revisar"
                                                    + " asignaciones existentes.");
                            }
                        }
                    }
                    try (PreparedStatement ps =
                            con.prepareStatement(
                                    "INSERT INTO tbl_mapeo_andenes(id_anden,id_lector) VALUES (?,?)"
                                        + " ON CONFLICT(id_anden) DO NOTHING")) {
                        ps.setString(1, entrada.getKey());
                        ps.setInt(2, entrada.getValue());
                        ps.executeUpdate();
                    }
                }
                st.execute("INSERT INTO tbl_migraciones_catalogo(version) VALUES ('andenes-v1')");
                con.commit();
            } catch (SQLException | RuntimeException ex) {
                con.rollback();
                throw ex;
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("No se pudo migrar el catálogo", ex);
        }
    }

    private static void renombrar(Connection con, String anterior, String nuevo, int lector)
            throws SQLException {
        try (PreparedStatement ps =
                con.prepareStatement("SELECT id_lector FROM tbl_mapeo_andenes WHERE id_anden=?")) {
            ps.setString(1, anterior);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return;
                if (rs.getInt(1) != lector)
                    throw new IllegalStateException("Asignación inesperada para " + anterior);
            }
        }
        try (PreparedStatement ps =
                con.prepareStatement("UPDATE tbl_mapeo_andenes SET id_anden=? WHERE id_anden=?")) {
            ps.setString(1, nuevo);
            ps.setString(2, anterior);
            ps.executeUpdate();
        }
    }

    public static boolean permite(String ramal, int lector) {
        if (ramal == null || lector < 1) return false;
        try (Connection con = ConexionSQLite.obtenerConexion();
                PreparedStatement ps =
                        con.prepareStatement(
                                """
SELECT 1 FROM tbl_mapeo_andenes m JOIN tbl_lectores l ON l.id_interno=m.lector_id_interno
JOIN tbl_anden_ramal r ON r.anden_id_interno=m.id_interno
WHERE l.numero=? AND m.activo=1 AND l.activo=1 AND r.ramal=?
""")) {
            ps.setInt(1, lector);
            ps.setString(2, ramal);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("No se pudieron verificar los permisos del lector", ex);
        }
    }

    public static void validar(String ramal, int lector) {
        if (!permite(ramal, lector))
            throw new IllegalArgumentException("Ramal incompatible con el lector seleccionado.");
    }

    /** Consulta si el catálogo asigna el lector al grupo TANDEM. */
    public static boolean esLecturaDeAndenCentral(int idLector) {
        try (var con = ConexionSQLite.obtenerConexion();
                var ps =
                        con.prepareStatement(
                                "SELECT grupo FROM tbl_mapeo_andenes WHERE id_lector=?")) {
            ps.setInt(1, idLector);
            try (var rs = ps.executeQuery()) {
                return rs.next() && "TANDEM".equals(rs.getString(1));
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("No se pudo resolver el lector", ex);
        }
    }
}
