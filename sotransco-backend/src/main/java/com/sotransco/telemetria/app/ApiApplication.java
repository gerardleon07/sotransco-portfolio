package com.sotransco.telemetria.app;

import com.sotransco.telemetria.concurrencia.GestorAndenD;
import com.sotransco.telemetria.concurrencia.GestorAndenTandem;
import com.sotransco.telemetria.concurrencia.GestorRutasPasoGuardado;
import com.sotransco.telemetria.estadistica.CalculadoraLambdaMu;
import com.sotransco.telemetria.estadistica.EstimadorRetrasoVial;
import com.sotransco.telemetria.modelo.Anden;
import com.sotransco.telemetria.persistencia.GestorPersistenciaAsincrona;
import com.sotransco.telemetria.persistencia.dao.TelemetriaDAO;
import com.sotransco.telemetria.persistencia.dao.UsuarioDAO;
import com.sotransco.telemetria.simulacion.MotorSED;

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

    private final UsuarioDAO usuarioDAO;
    private final PasswordEncoder passwordEncoder;

    // Inyección obligatoria de dependencias para el aprovisionamiento de seguridad
    public ApiApplication(UsuarioDAO usuarioDAO, PasswordEncoder passwordEncoder) {
        this.usuarioDAO = usuarioDAO;
        this.passwordEncoder = passwordEncoder;
    }

    public static void main(String[] args) {
        SpringApplication.run(ApiApplication.class, args);
    }

    @Override
    public void run(String... args) throws Exception {
        // Conserva las cuentas existentes. Solo aprovisiona una instalación vacía con secretos del
        // entorno.
        com.sotransco.telemetria.backend.SqlBackend.tx(
                con -> {
                    if (com.sotransco.telemetria.backend.SqlBackend.fila(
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
                    com.sotransco.telemetria.backend.SqlBackend.actualizar(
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
        com.sotransco.telemetria.persistencia.dao.CatalogoAndenes.migrar();
        return dao;
    }

    @Bean
    EstimadorRetrasoVial estimadorRetrasoVial(TelemetriaDAO dao) {
        return new EstimadorRetrasoVial(dao);
    }

    @Bean(destroyMethod = "close")
    CalculadoraLambdaMu calculadoraLambdaMu(
            com.sotransco.telemetria.backend.MetricasBackend metricas) {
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
