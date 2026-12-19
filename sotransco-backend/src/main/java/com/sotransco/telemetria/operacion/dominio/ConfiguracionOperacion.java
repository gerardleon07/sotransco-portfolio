package com.sotransco.telemetria.operacion.dominio;

import java.util.*;

public record ConfiguracionOperacion(double umbral, double desfase, List<Punto> puntos) {
    public record Punto(
            String idInterno,
            String codigo,
            int lector,
            String grupo,
            int capacidad,
            Set<String> ramales) {}

    public ConfiguracionOperacion {
        puntos = List.copyOf(puntos);
    }

    public static Set<String> ramalesGrupo(String grupo) {
        return switch (grupo) {
            case "D" -> Set.of("RUTA_53D");
            case "TANDEM" -> Set.of("RUTA_53E", "RUTA_53G");
            case "A" -> Set.of("RUTA_53A");
            case "J" -> Set.of("RUTA_53J");
            case "IDA", "REGRESO" -> Set.of("RUTA_53C", "RUTA_53K");
            default -> Set.of();
        };
    }

    public static ConfiguracionOperacion predeterminada(double umbral, double desfase) {
        List<Punto> puntos = new ArrayList<>();
        String[] codigos = {"2A", "2B", "53A", "53D-I", "53D-D", "53J", "EXT-IDA", "EXT-REG"};
        String[] grupos = {"TANDEM", "TANDEM", "A", "D", "D", "J", "IDA", "REGRESO"};
        for (int i = 0; i < codigos.length; i++)
            puntos.add(
                    new Punto(
                            codigos[i], codigos[i], i + 1, grupos[i], 1, ramalesGrupo(grupos[i])));
        return new ConfiguracionOperacion(umbral, desfase, puntos);
    }
}
