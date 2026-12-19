package com.sotransco.telemetria.acceso.sqlite;

import com.sotransco.telemetria.acceso.aplicacion.ConsultaUsuarios;
import com.sotransco.telemetria.acceso.dominio.Usuario;
import com.sotransco.telemetria.infraestructura.sqlite.ConexionSQLite;

import org.springframework.stereotype.Repository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;

@Repository
public class UsuarioDAO implements ConsultaUsuarios {

    public void guardar(Usuario usuario) {
        String sql =
                "INSERT INTO usuarios (id, username, password_hash, nombre, rol, entidadId) "
                        + "VALUES (?, ?, ?, ?, ?, ?)";

        try (Connection conexion = ConexionSQLite.obtenerConexion();
                PreparedStatement ps = conexion.prepareStatement(sql)) {
            ps.setLong(1, usuario.getId());
            ps.setString(2, usuario.getUsername());
            ps.setString(3, usuario.getPasswordHash());
            ps.setString(4, usuario.getNombre());
            ps.setString(5, usuario.getRol());
            if (usuario.getEntidadId() == null) {
                ps.setNull(6, Types.BIGINT);
            } else {
                ps.setLong(6, usuario.getEntidadId());
            }
            ps.executeUpdate();
        } catch (SQLException ex) {
            throw new RuntimeException("No se pudo guardar el usuario.", ex);
        }
    }

    @Override
    public Usuario buscarPorUsername(String username) {
        String sql = "SELECT * FROM usuarios WHERE username = ?";

        try (Connection conexion = ConexionSQLite.obtenerConexion();
                PreparedStatement ps = conexion.prepareStatement(sql)) {
            ps.setString(1, username);

            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }

                Object entidadIdObject = rs.getObject("entidadId");
                Long entidadId =
                        entidadIdObject == null ? null : ((Number) entidadIdObject).longValue();

                return new Usuario(
                        rs.getLong("id"),
                        rs.getString("username"),
                        rs.getString("password_hash"),
                        rs.getString("nombre"),
                        rs.getString("rol"),
                        entidadId);
            }
        } catch (SQLException ex) {
            throw new RuntimeException("No se pudo buscar el usuario por username.", ex);
        }
    }
}
