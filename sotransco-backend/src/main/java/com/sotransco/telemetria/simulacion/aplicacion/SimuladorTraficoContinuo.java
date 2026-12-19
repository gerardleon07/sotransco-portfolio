package com.sotransco.telemetria.simulacion.aplicacion;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class SimuladorTraficoContinuo {
    private final SesionSimulacion sesion;
    private final boolean automatico;

    public SimuladorTraficoContinuo(
            SesionSimulacion sesion,
            @Value("${telemetria.simulacion.automatica:false}") boolean automatico) {
        this.sesion = sesion;
        this.automatico = automatico;
    }

    @Scheduled(fixedDelay = 15000)
    public void ejecutarRafagaAleatoria() {
        if (automatico) sesion.rafaga().join();
    }
}
