package com.sotransco.telemetria.infraestructura.sqlite;

import com.sotransco.telemetria.despacho.aplicacion.DespachoBackend;
import com.sotransco.telemetria.monitoreo.sqlite.TelemetriaDAO;
import com.sotransco.telemetria.operacion.dominio.ConfiguracionOperacion;

import org.springframework.stereotype.Component;

@Component
public class EsquemaBackend {
    public EsquemaBackend(TelemetriaDAO dao) {
        SqlBackend.tx(
                con -> {
                    SqlBackend.columna(con, "tbl_bitacora_telemetria", "bus_id_interno", "TEXT");
                    SqlBackend.columna(con, "tbl_bitacora_telemetria", "ramal_snapshot", "TEXT");
                    SqlBackend.columna(con, "tbl_bitacora_telemetria", "placa_snapshot", "TEXT");
                    SqlBackend.columna(con, "tbl_autobuses", "id_interno", "TEXT");
                    SqlBackend.columna(con, "tbl_autobuses", "nombre_visible", "TEXT");
                    SqlBackend.columna(
                            con, "tbl_autobuses", "activo", "INTEGER NOT NULL DEFAULT 1");
                    SqlBackend.columna(
                            con, "tbl_autobuses", "version", "INTEGER NOT NULL DEFAULT 0");
                    SqlBackend.columna(con, "tbl_mapeo_andenes", "id_interno", "TEXT");
                    SqlBackend.columna(con, "tbl_mapeo_andenes", "nombre_visible", "TEXT");
                    SqlBackend.columna(con, "tbl_mapeo_andenes", "grupo", "TEXT");
                    SqlBackend.columna(
                            con, "tbl_mapeo_andenes", "capacidad", "INTEGER NOT NULL DEFAULT 1");
                    SqlBackend.columna(
                            con, "tbl_mapeo_andenes", "activo", "INTEGER NOT NULL DEFAULT 1");
                    SqlBackend.columna(
                            con, "tbl_mapeo_andenes", "version", "INTEGER NOT NULL DEFAULT 0");
                    SqlBackend.columna(con, "tbl_mapeo_andenes", "lector_id_interno", "TEXT");
                    try (var st = con.createStatement()) {
                        st.execute(
                                "UPDATE tbl_autobuses SET id_interno=lower(hex(randomblob(16)))"
                                        + " WHERE id_interno IS NULL");
                        st.execute(
                                "UPDATE tbl_mapeo_andenes SET id_interno=lower(hex(randomblob(16)))"
                                        + " WHERE id_interno IS NULL");
                        st.execute(
                                """
UPDATE tbl_bitacora_telemetria SET
bus_id_interno=(SELECT id_interno FROM tbl_autobuses a WHERE a.uid_tag=tbl_bitacora_telemetria.uid_tag),
ramal_snapshot=(SELECT ramal FROM tbl_autobuses a WHERE a.uid_tag=tbl_bitacora_telemetria.uid_tag),
placa_snapshot=(SELECT placa FROM tbl_autobuses a WHERE a.uid_tag=tbl_bitacora_telemetria.uid_tag)
WHERE bus_id_interno IS NULL
""");
                        st.execute(
                                "CREATE UNIQUE INDEX IF NOT EXISTS idx_bus_interno ON"
                                        + " tbl_autobuses(id_interno)");
                        var definicion =
                                SqlBackend.fila(
                                        con,
                                        "SELECT sql FROM sqlite_master WHERE type='table' AND"
                                                + " name='tbl_mapeo_andenes'");
                        if (definicion
                                .get("sql")
                                .toString()
                                .toUpperCase()
                                .contains("BETWEEN 1 AND 8")) {
                            st.execute(
                                    """
CREATE TABLE tbl_mapeo_andenes_v2 (
id_anden TEXT PRIMARY KEY,id_lector INTEGER NOT NULL CHECK(id_lector>0 AND id_lector<=65535),
id_interno TEXT,nombre_visible TEXT,grupo TEXT,capacidad INTEGER NOT NULL DEFAULT 1,
activo INTEGER NOT NULL DEFAULT 1,version INTEGER NOT NULL DEFAULT 0,lector_id_interno TEXT)
""");
                            st.execute(
                                    """
INSERT INTO tbl_mapeo_andenes_v2(id_anden,id_lector,id_interno,nombre_visible,grupo,capacidad,activo,version,lector_id_interno)
SELECT id_anden,id_lector,id_interno,nombre_visible,grupo,capacidad,activo,version,lector_id_interno FROM tbl_mapeo_andenes
""");
                            st.execute(
                                    "CREATE TABLE IF NOT EXISTS"
                                        + " tbl_mapeo_andenes_respaldo_backend_v1 AS SELECT * FROM"
                                        + " tbl_mapeo_andenes");
                            st.execute("DROP TABLE tbl_mapeo_andenes");
                            st.execute(
                                    "ALTER TABLE tbl_mapeo_andenes_v2 RENAME TO tbl_mapeo_andenes");
                        }
                        st.execute(
                                "CREATE UNIQUE INDEX IF NOT EXISTS idx_anden_interno ON"
                                        + " tbl_mapeo_andenes(id_interno)");
                        st.execute(
                                "UPDATE tbl_autobuses SET nombre_visible=id WHERE nombre_visible IS"
                                        + " NULL");
                        st.execute(
                                "UPDATE tbl_mapeo_andenes SET nombre_visible=id_anden WHERE"
                                        + " nombre_visible IS NULL");
                        st.execute(
                                """
UPDATE tbl_mapeo_andenes SET grupo=CASE id_anden
WHEN '2A' THEN 'TANDEM' WHEN '2B' THEN 'TANDEM' WHEN '53A' THEN 'A'
WHEN '53J' THEN 'J' WHEN '53D-I' THEN 'D' WHEN '53D-D' THEN 'D'
WHEN 'EXT-IDA' THEN 'IDA' WHEN 'EXT-REG' THEN 'REGRESO' ELSE 'SIN_GRUPO' END
WHERE grupo IS NULL
""");
                        st.execute(
                                """
CREATE TABLE IF NOT EXISTS tbl_lectores (
id_interno TEXT PRIMARY KEY, numero INTEGER NOT NULL UNIQUE CHECK(numero>0),
nombre TEXT NOT NULL, activo INTEGER NOT NULL DEFAULT 1, version INTEGER NOT NULL DEFAULT 0)
""");
                        st.execute(
                                """
INSERT INTO tbl_lectores(id_interno,numero,nombre)
SELECT lower(hex(randomblob(16))),id_lector,'Lector '||id_lector
FROM tbl_mapeo_andenes WHERE id_lector NOT IN (SELECT numero FROM tbl_lectores)
GROUP BY id_lector
""");
                        st.execute(
                                """
UPDATE tbl_mapeo_andenes SET lector_id_interno=(SELECT id_interno FROM tbl_lectores
WHERE numero=tbl_mapeo_andenes.id_lector) WHERE lector_id_interno IS NULL
""");
                        st.execute(
                                "CREATE UNIQUE INDEX IF NOT EXISTS idx_anden_lector_interno ON"
                                        + " tbl_mapeo_andenes(lector_id_interno)");
                        st.execute(
                                "CREATE TABLE IF NOT EXISTS tbl_anden_ramal (anden_id_interno TEXT"
                                        + " NOT NULL,ramal TEXT NOT NULL,PRIMARY"
                                        + " KEY(anden_id_interno,ramal))");
                        st.execute(
                                "CREATE TABLE IF NOT EXISTS tbl_backend_migraciones (version TEXT"
                                        + " PRIMARY KEY)");
                        var migrada =
                                SqlBackend.fila(
                                        con,
                                        "SELECT version FROM tbl_backend_migraciones WHERE"
                                                + " version='catalogo-dinamico-v1'");
                        if (migrada == null) {
                            for (var punto :
                                    SqlBackend.filas(
                                            con,
                                            "SELECT id_interno,grupo FROM tbl_mapeo_andenes")) {
                                for (String ramal :
                                        ConfiguracionOperacion.ramalesGrupo(
                                                punto.get("grupo").toString()))
                                    SqlBackend.actualizar(
                                            con,
                                            "INSERT OR IGNORE INTO tbl_anden_ramal VALUES (?,?)",
                                            punto.get("id_interno"),
                                            ramal);
                            }
                            st.execute(
                                    "INSERT INTO tbl_backend_migraciones VALUES"
                                            + " ('catalogo-dinamico-v1')");
                        }
                        st.execute(
                                """
CREATE TABLE IF NOT EXISTS tbl_parametros_app (
id INTEGER PRIMARY KEY CHECK(id=1),umbral REAL NOT NULL,desfase REAL NOT NULL,version INTEGER NOT NULL DEFAULT 0)
""");
                        st.execute(
                                "INSERT OR IGNORE INTO tbl_parametros_app(id,umbral,desfase) VALUES"
                                        + " (1,5.0,15.0)");
                        st.execute(
                                """
CREATE TABLE IF NOT EXISTS tbl_sesiones_acceso (
token_hash TEXT PRIMARY KEY, username TEXT NOT NULL,expira_ms INTEGER NOT NULL)
""");
                        st.execute(
                                """
CREATE TABLE IF NOT EXISTS tbl_auditoria_settings (
id INTEGER PRIMARY KEY AUTOINCREMENT,instante TEXT NOT NULL,actor TEXT NOT NULL,
entidad TEXT NOT NULL,id_interno TEXT NOT NULL,antes TEXT,despues TEXT NOT NULL)
""");
                        st.execute(
                                """
CREATE TABLE IF NOT EXISTS tbl_rfid_recibidas (
orden INTEGER PRIMARY KEY AUTOINCREMENT,entorno TEXT NOT NULL,canal TEXT NOT NULL,
dispositivo TEXT NOT NULL,mensaje_id TEXT NOT NULL,huella TEXT NOT NULL,recibido_ms INTEGER NOT NULL,
instante_ms INTEGER NOT NULL,uid_tag TEXT NOT NULL,id_lector INTEGER NOT NULL,
bus_id_interno TEXT,lector_id_interno TEXT,anden_id_interno TEXT,
codigo_bus_snapshot TEXT,placa_snapshot TEXT,ramal_snapshot TEXT,codigo_anden_snapshot TEXT,
tipo TEXT NOT NULL,recorrido_id TEXT,fase TEXT,anomalia TEXT,aplicada INTEGER NOT NULL DEFAULT 0,
UNIQUE(entorno,dispositivo,mensaje_id))
""");
                        st.execute(
                                "CREATE INDEX IF NOT EXISTS idx_rfid_canal ON"
                                        + " tbl_rfid_recibidas(entorno,canal,instante_ms,orden)");
                        st.execute(
                                """
CREATE TABLE IF NOT EXISTS tbl_estado_observado (
entorno TEXT NOT NULL,canal TEXT NOT NULL,bus_id_interno TEXT NOT NULL,
anden_id_interno TEXT,ultimo_ms INTEGER NOT NULL,recorrido_id TEXT,estado TEXT NOT NULL,
PRIMARY KEY(entorno,canal,bus_id_interno))
""");
                        st.execute(
                                """
CREATE TABLE IF NOT EXISTS tbl_conductores (
id_interno TEXT PRIMARY KEY,nombre TEXT NOT NULL,documento TEXT,
telefono TEXT,activo INTEGER NOT NULL DEFAULT 1,version INTEGER NOT NULL DEFAULT 0)
""");
                        st.execute(
                                """
CREATE TABLE IF NOT EXISTS tbl_conductor_autobus (
conductor_id_interno TEXT NOT NULL,autobus_id_interno TEXT NOT NULL,
desde_ms INTEGER NOT NULL, hasta_ms INTEGER,
PRIMARY KEY(conductor_id_interno,autobus_id_interno,desde_ms),
FOREIGN KEY(conductor_id_interno) REFERENCES tbl_conductores(id_interno),
FOREIGN KEY(autobus_id_interno) REFERENCES tbl_autobuses(id_interno))
""");
                        st.execute(
                                """
                                CREATE TABLE IF NOT EXISTS tbl_experimentos_historicos (
                                id TEXT PRIMARY KEY,creado_ms INTEGER NOT NULL,fecha TEXT NOT NULL,
                                ruta TEXT NOT NULL,franja TEXT NOT NULL,casos_json TEXT NOT NULL,
                                resultado_json TEXT NOT NULL)
                                """);
                        st.execute(
                                "CREATE INDEX IF NOT EXISTS idx_experimentos_fecha ON"
                                        + " tbl_experimentos_historicos(fecha,creado_ms)");
                        st.execute(
                                "CREATE INDEX IF NOT EXISTS idx_rfid_pagina ON"
                                        + " tbl_rfid_recibidas(entorno,canal,orden)");
                        st.execute(
                                "CREATE INDEX IF NOT EXISTS idx_rfid_posicion ON"
                                    + " tbl_rfid_recibidas(entorno,canal,anden_id_interno,instante_ms)"
                                    + " WHERE aplicada=1");
                        st.execute(
                                "CREATE INDEX IF NOT EXISTS idx_observado_posicion ON"
                                        + " tbl_estado_observado(entorno,canal,anden_id_interno)");
                    }
                    DespachoBackend.inicializar(con);
                    return null;
                });
    }
}
