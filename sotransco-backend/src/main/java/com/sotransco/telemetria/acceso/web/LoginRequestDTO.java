package com.sotransco.telemetria.acceso.web;

public class LoginRequestDTO {
    private String username;
    private String password;

    // Constructor vacío obligatorio para que Spring Boot (Jackson)
    // pueda deserializar el JSON que viene desde React
    public LoginRequestDTO() {}

    public LoginRequestDTO(String username, String password) {
        this.username = username;
        this.password = password;
    }

    // Getters y Setters
    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getPassword() {
        return password;
    }

    public void setPassword(String password) {
        this.password = password;
    }
}
