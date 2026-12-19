package com.sotransco.telemetria.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.LinkedHashMap;
import java.util.Map;

@ConfigurationProperties(prefix = "telemetria")
public class TelemetriaProperties {

    private Map<String, Integer> andenes = new LinkedHashMap<>();

    public Map<String, Integer> getAndenes() {
        return andenes;
    }

    public void setAndenes(Map<String, Integer> andenes) {
        this.andenes = andenes == null ? new LinkedHashMap<>() : new LinkedHashMap<>(andenes);
    }
}
