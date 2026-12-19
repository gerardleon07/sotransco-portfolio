package com.sotransco.telemetria.servicio;

import com.sotransco.telemetria.dto.UsuarioResponseDTO;
import com.sotransco.telemetria.modelo.Usuario;
import com.sotransco.telemetria.persistencia.dao.UsuarioDAO;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class UsuarioServicio {

    private final UsuarioDAO usuarioDAO;
    private final PasswordEncoder passwordEncoder;

    public UsuarioServicio(UsuarioDAO usuarioDAO, PasswordEncoder passwordEncoder) {
        this.usuarioDAO = usuarioDAO;
        this.passwordEncoder = passwordEncoder;
    }

    public UsuarioResponseDTO autenticar(String username, String passwordRaw) {
        Usuario usuario = usuarioDAO.buscarPorUsername(username);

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
