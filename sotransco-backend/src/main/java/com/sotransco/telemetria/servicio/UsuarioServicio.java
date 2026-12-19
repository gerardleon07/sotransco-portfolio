// src/main/java/com/sotransco/telemetria/servicio/UsuarioServicio.java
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
            return null; // El usuario no existe
        }

        // 2. Comparar la contraseña en texto plano con el hash usando BCrypt
        // passwordEncoder.matches(textoPlano, hashGuardado)
        if (passwordEncoder.matches(passwordRaw, usuario.getPasswordHash())) {
            // Si coincide, mapeamos al DTO seguro que viajará al frontend de React
            return new UsuarioResponseDTO(
                    usuario.getUsername(),
                    usuario.getNombre(),
                    usuario.getRol()
            );
        }

        return null; // Contraseña incorrecta
    }

    // Método útil para cuando registres nuevos usuarios o motoristas en el sistema
    public String registrarContrasena(String passwordRaw) {
        return passwordEncoder.encode(passwordRaw);
    }
}
