package org.sanmarcux.addressbook.domain;

/**
 * Usuario del sistema. El password se almacena con el formato legado de MySQL
 * ({@code *SHA1(SHA1(pwd))}) para mantener compatibilidad con la base de datos existente.
 */
public record Usuario(int usuId, String usuUsuario, String usuPassword, Role role) {

    public enum Role {
        ADMIN, USER
    }
}
