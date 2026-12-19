package com.sotransco.telemetria.acceso.aplicacion;

public class UsuarioResponseDTO {
    private String username;
    private String nombre;
    private String rol;

    public UsuarioResponseDTO(String username, String nombre, String rol) {
        this.username = username;
        this.nombre = nombre;
        this.rol = rol;
    }

    // Getters y Setters
    public String getUsername() {
        return username;
    }

    public String getNombre() {
        return nombre;
    }

    public String getRol() {
        return rol;
    }
}
