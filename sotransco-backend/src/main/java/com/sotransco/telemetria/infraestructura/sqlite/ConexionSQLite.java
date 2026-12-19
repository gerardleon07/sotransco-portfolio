package com.sotransco.telemetria.infraestructura.sqlite;

import java.sql.*;
import java.util.HashSet;
import java.util.Set;

public final class ConexionSQLite {
    private static final Set<String> CONFIGURADAS = new HashSet<>();

    private ConexionSQLite() {}

    public static Connection obtenerConexion() throws SQLException {
        String entorno = System.getenv("SOTRANSCO_SQLITE_URL");
        String url =
                System.getProperty(
                        "sotransco.sqlite.url",
                        entorno == null || entorno.isBlank()
                                ? "jdbc:sqlite:sotransco_telemetria.db"
                                : entorno);
        if (!url.startsWith("jdbc:sqlite:")) throw new SQLException("Se requiere una URL SQLite");
        Connection con = DriverManager.getConnection(url);
        try {
            try (var st = con.createStatement()) {
                st.execute("PRAGMA busy_timeout=5000");
            }
            synchronized (CONFIGURADAS) {
                if (!CONFIGURADAS.contains(url)) {
                    try (var st = con.createStatement()) {
                        st.execute("PRAGMA journal_mode=WAL");
                    }
                    CONFIGURADAS.add(url);
                }
            }
            try (var st = con.createStatement()) {
                st.execute("PRAGMA synchronous=NORMAL");
            }
            return con;
        } catch (SQLException ex) {
            con.close();
            throw ex;
        }
    }
}
