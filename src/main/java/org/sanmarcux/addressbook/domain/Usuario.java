package org.sanmarcux.addressbook.domain;

/**
 * Usuario del sistema. {@code usuPassword} es el hash bcrypt, nunca la contraseña.
 */
public record Usuario(int usuId, String usuUsuario, String usuPassword, Role role) {

    public enum Role {
        ADMIN, USER
    }
}
