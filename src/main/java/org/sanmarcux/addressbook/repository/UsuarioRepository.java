package org.sanmarcux.addressbook.repository;

import org.sanmarcux.addressbook.domain.Usuario;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Optional;

@Repository
public class UsuarioRepository {

    private final JdbcTemplate jdbc;

    public UsuarioRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Usuario> findByUsername(final String username) {
        String sql = "SELECT usu_id, usu_usuario, usu_password, usu_role FROM usuario WHERE usu_usuario = ?";
        return jdbc.query(sql, (rs, rowNum) -> new Usuario(rs.getInt("usu_id"), rs.getString("usu_usuario"),
                rs.getString("usu_password"), Usuario.Role.valueOf(rs.getString("usu_role"))), username)
                .stream().findFirst();
    }

    public void actualizarUltimoAcceso(final int usuId) {
        jdbc.update("UPDATE usuario SET last_login = ? WHERE usu_id = ?", LocalDateTime.now(), usuId);
    }
}
