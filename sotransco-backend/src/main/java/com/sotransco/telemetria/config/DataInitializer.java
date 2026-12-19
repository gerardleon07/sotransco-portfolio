package com.sotransco.telemetria.config;

import com.sotransco.telemetria.infraestructura.sqlite.EsquemaBackend;
import com.sotransco.telemetria.infraestructura.sqlite.SqlBackend;

import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class DataInitializer implements CommandLineRunner {
    public DataInitializer(EsquemaBackend esquema) {}

    @Override
    public void run(String... args) {
        if (!"true".equalsIgnoreCase(System.getenv("SOTRANSCO_DATOS_PRUEBA"))) return;
        String[][] unidades = {
            {"AB-101", "AB7001", "RUTA_53C", "TAG-RFID-BUS-01"},
            {"TEST-C-IDA-01", "TEST-C-IDA-01", "RUTA_53C", "TAG-TEST-C-IDA-01"},
            {"TEST-C-IDA-02", "TEST-C-IDA-02", "RUTA_53C", "TAG-TEST-C-IDA-02"},
            {"TEST-C-IDA-03", "TEST-C-IDA-03", "RUTA_53C", "TAG-TEST-C-IDA-03"},
            {"TEST-C-IDA-04", "TEST-C-IDA-04", "RUTA_53C", "TAG-TEST-C-IDA-04"},
            {"TEST-C-IDA-05", "TEST-C-IDA-05", "RUTA_53C", "TAG-TEST-C-IDA-05"},
            {"TEST-C-REG-01", "TEST-C-REG-01", "RUTA_53C", "TAG-TEST-C-REG-01"},
            {"TEST-C-REG-02", "TEST-C-REG-02", "RUTA_53C", "TAG-TEST-C-REG-02"},
            {"TEST-C-REG-03", "TEST-C-REG-03", "RUTA_53C", "TAG-TEST-C-REG-03"},
            {"TEST-C-REG-04", "TEST-C-REG-04", "RUTA_53C", "TAG-TEST-C-REG-04"},
            {"TEST-C-REG-05", "TEST-C-REG-05", "RUTA_53C", "TAG-TEST-C-REG-05"},
            {"TEST-D01", "TEST-D01", "RUTA_53D", "TAG-TEST-D01"},
            {"TEST-D02", "TEST-D02", "RUTA_53D", "TAG-TEST-D02"},
            {"TEST-D03", "TEST-D03", "RUTA_53D", "TAG-TEST-D03"},
            {"TEST-E01", "TEST-E01", "RUTA_53E", "TAG-TEST-E01"},
            {"TEST-G01", "TEST-G01", "RUTA_53G", "TAG-TEST-G01"},
            {"TEST-G02", "TEST-G02", "RUTA_53G", "TAG-TEST-G02"},
            {"TEST-A01", "TEST-A01", "RUTA_53A", "TAG-TEST-A01"},
            {"TEST-A02", "TEST-A02", "RUTA_53A", "TAG-TEST-A02"},
            {"TEST-J01", "TEST-J01", "RUTA_53J", "TAG-TEST-J01"},
            {"TEST-J02", "TEST-J02", "RUTA_53J", "TAG-TEST-J02"},
            {"TEST-K01", "TEST-K01", "RUTA_53K", "TAG-TEST-K01"}
        };
        SqlBackend.tx(
                con -> {
                    if (SqlBackend.fila(
                                    con,
                                    "SELECT version FROM tbl_backend_migraciones WHERE"
                                            + " version='datos-prueba-backend-v2'")
                            != null) return null;
                    for (String[] u : unidades) {
                        if (SqlBackend.fila(
                                        con,
                                        "SELECT id FROM tbl_autobuses WHERE id=? OR uid_tag=?",
                                        u[0],
                                        u[3])
                                != null) continue;
                        SqlBackend.actualizar(
                                con,
                                """
INSERT INTO tbl_autobuses(id,id_interno,nombre_visible,placa,ramal,uid_tag,capacidad,estado,activo,version)
VALUES (?,?,?,?,?,?,50,'EN_CAMINO',1,0)
""",
                                u[0],
                                UUID.randomUUID().toString(),
                                u[0],
                                u[1],
                                u[2],
                                u[3]);
                    }
                    SqlBackend.actualizar(
                            con,
                            "INSERT INTO tbl_backend_migraciones(version) VALUES"
                                    + " ('datos-prueba-backend-v2')");
                    return null;
                });
    }
}
