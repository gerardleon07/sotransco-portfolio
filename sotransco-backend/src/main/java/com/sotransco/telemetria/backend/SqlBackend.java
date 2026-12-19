package com.sotransco.telemetria.backend;

import com.sotransco.telemetria.persistencia.ConexionSQLite;

import java.sql.*;
import java.util.*;

public final class SqlBackend {
    private SqlBackend() {}

    @FunctionalInterface
    public interface Trabajo<T> {
        T ejecutar(Connection con) throws Exception;
    }

    public static <T> T tx(Trabajo<T> trabajo) {
        try (Connection con = ConexionSQLite.obtenerConexion()) {
            con.setAutoCommit(false);
            try {
                T resultado = trabajo.ejecutar(con);
                con.commit();
                return resultado;
            } catch (Exception ex) {
                try {
                    con.rollback();
                } catch (SQLException rollback) {
                    ex.addSuppressed(rollback);
                }
                if (ex instanceof RuntimeException runtime) throw runtime;
                throw new IllegalStateException(
                        "No se pudo completar la operación de base de datos", ex);
            }
        } catch (SQLException ex) {
            throw new IllegalStateException("No se pudo abrir la base de datos", ex);
        }
    }

    /**
     * Reserve the SQLite writer before reading; acknowledge only after durable commit. The
     * connection busy_timeout bounds contention; a rejected request can reuse its messageId.
     */
    public static <T> T escritura(Trabajo<T> trabajo) {
        try (Connection con = ConexionSQLite.obtenerConexion();
                Statement st = con.createStatement()) {
            st.execute("BEGIN IMMEDIATE");
            try {
                T resultado = trabajo.ejecutar(con);
                st.execute("COMMIT");
                return resultado;
            } catch (Exception ex) {
                try {
                    st.execute("ROLLBACK");
                } catch (SQLException rollback) {
                    ex.addSuppressed(rollback);
                }
                if (ex instanceof RuntimeException runtime) throw runtime;
                throw new IllegalStateException(
                        "No se pudo registrar la lectura; reintente con el mismo mensajeId", ex);
            }
        } catch (SQLException ex) {
            throw new IllegalStateException(
                    "Persistencia ocupada; reintente con el mismo mensajeId", ex);
        }
    }

    public static void parametros(PreparedStatement ps, Object... valores) throws SQLException {
        for (int i = 0; i < valores.length; i++) ps.setObject(i + 1, valores[i]);
    }

    public static int actualizar(Connection con, String sql, Object... valores)
            throws SQLException {
        try (var ps = con.prepareStatement(sql)) {
            parametros(ps, valores);
            return ps.executeUpdate();
        }
    }

    public static List<Map<String, Object>> filas(Connection con, String sql, Object... valores)
            throws SQLException {
        try (var ps = con.prepareStatement(sql)) {
            parametros(ps, valores);
            try (var rs = ps.executeQuery()) {
                List<Map<String, Object>> filas = new ArrayList<>();
                var meta = rs.getMetaData();
                while (rs.next()) {
                    Map<String, Object> fila = new LinkedHashMap<>();
                    for (int i = 1; i <= meta.getColumnCount(); i++)
                        fila.put(meta.getColumnLabel(i), rs.getObject(i));
                    filas.add(fila);
                }
                return filas;
            }
        }
    }

    public static Map<String, Object> fila(Connection con, String sql, Object... valores)
            throws SQLException {
        var filas = filas(con, sql, valores);
        return filas.isEmpty() ? null : filas.get(0);
    }

    public static String texto(Map<String, Object> fila, String clave) {
        Object valor = fila.get(clave);
        return valor == null ? null : valor.toString();
    }

    public static long numero(Map<String, Object> fila, String clave) {
        return ((Number) fila.get(clave)).longValue();
    }

    public static void columna(Connection con, String tabla, String nombre, String tipo)
            throws SQLException {
        boolean existe = false;
        try (var st = con.createStatement();
                var rs = st.executeQuery("PRAGMA table_info(" + tabla + ")")) {
            while (rs.next()) if (nombre.equals(rs.getString("name"))) existe = true;
        }
        if (!existe)
            try (var st = con.createStatement()) {
                st.execute("ALTER TABLE " + tabla + " ADD COLUMN " + nombre + " " + tipo);
            }
    }
}
