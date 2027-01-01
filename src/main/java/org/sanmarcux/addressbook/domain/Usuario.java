package org.sanmarcux.addressbook.domain;

/**
 * Usuario del sistema. {@code usuPassword} es el hash bcrypt, nunca la contraseña.
 */
public record Usuario(int usuId, String usuUsuario, String usuPassword, Role role) {

    public enum Role {
        ADMIN, USER
    }

    /** Sin el hash ni el nombre, para que no lleguen a los logs. */
    @Override
    public String toString() {
        return "Usuario[usuId=" + usuId + ", role=" + role + "]";
    }
}
