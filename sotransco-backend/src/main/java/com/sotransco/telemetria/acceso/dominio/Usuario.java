package com.sotransco.telemetria.acceso.dominio;

/** Representa un usuario del sistema. */
public class Usuario {

    private long id;
    private String username;
    private String passwordHash;
    private String nombre;
    private String rol;
    private Long entidadId;

    public Usuario() {}

    public Usuario(
            long id,
            String username,
            String passwordHash,
            String nombre,
            String rol,
            Long entidadId) {
        this.id = id;
        this.username = username;
        this.passwordHash = passwordHash;
        this.nombre = nombre;
        this.rol = rol;
        this.entidadId = entidadId;
    }

    public long getId() {
        return id;
    }

    public void setId(long id) {
        this.id = id;
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public String getNombre() {
        return nombre;
    }

    public void setNombre(String nombre) {
        this.nombre = nombre;
    }

    public String getRol() {
        return rol;
    }

    public void setRol(String rol) {
        this.rol = rol;
    }

    public Long getEntidadId() {
        return entidadId;
    }

    public void setEntidadId(Long entidadId) {
        this.entidadId = entidadId;
    }
}
