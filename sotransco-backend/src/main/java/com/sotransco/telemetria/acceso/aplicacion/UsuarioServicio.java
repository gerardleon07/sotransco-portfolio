package com.sotransco.telemetria.acceso.aplicacion;

import com.sotransco.telemetria.acceso.dominio.Usuario;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class UsuarioServicio {

    private final ConsultaUsuarios usuarios;
    private final PasswordEncoder passwordEncoder;

    public UsuarioServicio(ConsultaUsuarios usuarios, PasswordEncoder passwordEncoder) {
        this.usuarios = usuarios;
        this.passwordEncoder = passwordEncoder;
    }

    public UsuarioResponseDTO autenticar(String username, String passwordRaw) {
        Usuario usuario = usuarios.buscarPorUsername(username);

        if (usuario == null) {
            return null;
        }

        if (passwordEncoder.matches(passwordRaw, usuario.getPasswordHash())) {
            return new UsuarioResponseDTO(
                    usuario.getUsername(), usuario.getNombre(), usuario.getRol());
        }

        return null;
    }

    public String registrarContrasena(String passwordRaw) {
        return passwordEncoder.encode(passwordRaw);
    }
}
