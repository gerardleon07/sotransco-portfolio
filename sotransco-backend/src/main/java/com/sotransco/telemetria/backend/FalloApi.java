package com.sotransco.telemetria.backend;

public final class FalloApi extends RuntimeException {
    private final int estado;
    private final String codigo;

    public FalloApi(int estado, String codigo, String mensaje) {
        super(mensaje);
        this.estado = estado;
        this.codigo = codigo;
    }

    public int estado() {
        return estado;
    }

    public String codigo() {
        return codigo;
    }

    public static FalloApi invalido(String mensaje) {
        return new FalloApi(400, "PETICION_INVALIDA", mensaje);
    }

    public static FalloApi conflicto(String mensaje) {
        return new FalloApi(409, "CONFLICTO", mensaje);
    }
}
