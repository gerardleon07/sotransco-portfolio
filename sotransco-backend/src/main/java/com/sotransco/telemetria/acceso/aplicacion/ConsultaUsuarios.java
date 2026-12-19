package com.sotransco.telemetria.acceso.aplicacion;

import com.sotransco.telemetria.modelo.Usuario;

@FunctionalInterface
public interface ConsultaUsuarios {
    /** Devuelve null cuando el nombre no pertenece a ninguna cuenta. */
    Usuario buscarPorUsername(String username);
}
