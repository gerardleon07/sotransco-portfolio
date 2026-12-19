package com.sotransco.telemetria.app;

import com.sotransco.telemetria.config.DashboardProperties;
import com.sotransco.telemetria.config.TelemetriaProperties;
import com.sotransco.telemetria.infraestructura.sqlite.CatalogoAndenes;
import com.sotransco.telemetria.infraestructura.sqlite.SqlBackend;
import com.sotransco.telemetria.metricas.aplicacion.CalculadoraLambdaMu;
import com.sotransco.telemetria.metricas.aplicacion.EstimadorRetrasoVial;
import com.sotransco.telemetria.metricas.aplicacion.MetricasBackend;
import com.sotransco.telemetria.operacion.concurrencia.GestorAndenD;
import com.sotransco.telemetria.operacion.concurrencia.GestorAndenTandem;
import com.sotransco.telemetria.operacion.concurrencia.GestorRutasPasoGuardado;
import com.sotransco.telemetria.operacion.dominio.Anden;
import com.sotransco.telemetria.simulacion.dominio.MotorSED;
import com.sotransco.telemetria.monitoreo.sqlite.GestorPersistenciaAsincrona;
import com.sotransco.telemetria.monitoreo.sqlite.TelemetriaDAO;

import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@SpringBootApplication(scanBasePackages = "com.sotransco.telemetria")
@EnableConfigurationProperties({TelemetriaProperties.class, DashboardProperties.class})
@EnableScheduling
public class ApiApplication implements CommandLineRunner {

    private final PasswordEncoder passwordEncoder;

    public ApiApplication(PasswordEncoder passwordEncoder) {
        this.passwordEncoder = passwordEncoder;
    }

    public static void main(String[] args) {
        SpringApplication.run(ApiApplication.class, args);
    }

    @Override
    public void run(String... args) throws Exception {
        // Conserva las cuentas existentes. Solo aprovisiona una instalación vacía con secretos del
        // entorno.
        SqlBackend.tx(
                con -> {
                    if (SqlBackend.fila(
                                    con, "SELECT id FROM usuarios WHERE rol='ROLE_ADMIN' LIMIT 1")
                            != null) return null;
                    String usuario =
                            System.getProperty(
                                    "sotransco.admin.inicial.usuario",
                                    System.getenv("SOTRANSCO_ADMIN_INICIAL_USUARIO"));
                    String password =
                            System.getProperty(
                                    "sotransco.admin.inicial.password",
                                    System.getenv("SOTRANSCO_ADMIN_INICIAL_PASSWORD"));
                    if (usuario == null
                            || usuario.isBlank()
                            || password == null
                            || password.length() < 12)
                        throw new IllegalStateException(
                                "Configura un administrador inicial mediante las variables"
                                        + " SOTRANSCO_ADMIN_INICIAL_USUARIO y"
                                        + " SOTRANSCO_ADMIN_INICIAL_PASSWORD");
                    SqlBackend.actualizar(
                            con,
                            "INSERT INTO usuarios(username,password_hash,nombre,rol) VALUES"
                                    + " (?,?,?,'ROLE_ADMIN')",
                            usuario,
                            passwordEncoder.encode(password),
                            usuario);
                    return null;
                });
    }

    @Bean
    TelemetriaDAO telemetriaDAO(TelemetriaProperties properties) {
        TelemetriaDAO dao = new TelemetriaDAO();
        dao.inicializarTablas();
        CatalogoAndenes.migrar();
        return dao;
    }

    @Bean
    EstimadorRetrasoVial estimadorRetrasoVial(TelemetriaDAO dao) {
        return new EstimadorRetrasoVial(dao);
    }

    @Bean(destroyMethod = "close")
    CalculadoraLambdaMu calculadoraLambdaMu(MetricasBackend metricas) {
        return new CalculadoraLambdaMu(metricas);
    }

    @Bean(destroyMethod = "close")
    GestorPersistenciaAsincrona gestorPersistenciaAsincrona(TelemetriaDAO dao) {
        return new GestorPersistenciaAsincrona(dao);
    }

    @Bean(destroyMethod = "close")
    ExecutorService executorVirtual() {
        return Executors.newVirtualThreadPerTaskExecutor();
    }

    @Bean
    GestorAndenD gestorAndenD() {
        return new GestorAndenD(
                new Anden("ANDEN_IZQUIERDO_53D", 1), new Anden("ANDEN_DERECHO_53D", 1));
    }

    @Bean
    GestorAndenTandem gestorAndenTandem() {
        return new GestorAndenTandem(
                new Anden("ANDEN_CENTRAL_2A", 1), new Anden("ANDEN_CENTRAL_2B", 1));
    }

    @Bean
    GestorRutasPasoGuardado gestorRutasPasoGuardado() {
        return new GestorRutasPasoGuardado(new Anden("ANDEN_EXCLUSIVO_53A", 1), 5);
    }

    @Bean(destroyMethod = "close")
    MotorSED motorSED(
            GestorAndenD gestorAndenD,
            GestorAndenTandem gestorAndenTandem,
            GestorRutasPasoGuardado gestorRutasPasoGuardado) {
        return new MotorSED(gestorAndenD, gestorAndenTandem, gestorRutasPasoGuardado);
    }
}
