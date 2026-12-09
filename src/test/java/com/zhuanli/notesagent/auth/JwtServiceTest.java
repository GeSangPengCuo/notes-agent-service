package com.zhuanli.notesagent.auth;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class JwtServiceTest {

    private final JwtService jwtService = new JwtService("unit-test-secret-must-be-at-least-32-bytes-long", 1);

    @Test
    void issueThenParseReturnsSameUserId() {
        String token = jwtService.issue(42L, "alice");
        assertEquals(42L, jwtService.parseUserId(token));
    }

    @Test
    void tamperedTokenIsRejected() {
        String token = jwtService.issue(42L, "alice");
        String tampered = token.substring(0, token.length() - 2) + "xx";
        assertThrows(Exception.class, () -> jwtService.parseUserId(tampered));
    }

    @Test
    void tokenSignedWithAnotherSecretIsRejected() {
        JwtService other = new JwtService("another-secret-also-at-least-32-bytes-long!!", 1);
        String token = other.issue(1L, "bob");
        assertThrows(Exception.class, () -> jwtService.parseUserId(token));
    }
}
