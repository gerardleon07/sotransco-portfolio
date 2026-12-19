package com.sotransco.telemetria.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "dashboard")
public class DashboardProperties {

    private double ventanaMinutos = 60.0;
    private String eventoLlegada = "ASIGNACION_ANDEN";
    private String eventoServicio = "DESPACHO";

    public double getVentanaMinutos() {
        return ventanaMinutos;
    }

    public void setVentanaMinutos(double ventanaMinutos) {
        this.ventanaMinutos = ventanaMinutos;
    }

    public String getEventoLlegada() {
        return eventoLlegada;
    }

    public void setEventoLlegada(String eventoLlegada) {
        this.eventoLlegada = eventoLlegada;
    }

    public String getEventoServicio() {
        return eventoServicio;
    }

    public void setEventoServicio(String eventoServicio) {
        this.eventoServicio = eventoServicio;
    }
}
