package com.sotransco.telemetria.simulacion.aplicacion;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class SimuladorRunner {
    private final SesionSimulacion sesion;
    private final double minutos;

    public SimuladorRunner(
            SesionSimulacion sesion,
            @Value("${telemetria.simulacion.minutos-tick:1.0}") double minutos) {
        this.sesion = sesion;
        this.minutos = minutos;
    }

    @Scheduled(fixedDelayString = "${telemetria.simulacion.tick-ms:1000}")
    public void tick() {
        sesion.tick(minutos).join();
    }
}
