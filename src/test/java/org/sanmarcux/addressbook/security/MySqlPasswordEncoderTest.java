package org.sanmarcux.addressbook.security;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MySqlPasswordEncoderTest {

    private final MySqlPasswordEncoder encoder = new MySqlPasswordEncoder();

    /** Los hashes de data.sql: si esto falla, los usuarios existentes no podrían autenticarse. */
    @Test
    void encodesTheSeededHashes() {
        assertEquals("*68AB655AF1DDBDB3179671D16EB5B698564AC722", encoder.encode("4dm1n"));
        assertEquals("*6BB4837EB74329105EE4568DDA7DC67ED2CA2AD9", encoder.encode("123456"));
        assertFalse(encoder.matches("wrong", encoder.encode("4dm1n")));
    }

    @Test
    void matchesIsCaseInsensitiveOnHash() {
        String storedLower = "*68ab655af1ddbdb3179671d16eb5b698564ac722";
        assertTrue(encoder.matches("4dm1n", storedLower));
    }

    @Test
    void nullSafe() {
        assertFalse(encoder.matches(null, "*ABC"));
        assertFalse(encoder.matches("x", null));
    }
}
