package com.myinterview.security;

import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pure unit tests for JWT issuing/parsing. Uses a throwaway test secret only.
 */
class JwtServiceTest {

    /** 48 bytes, well above the 32-byte HMAC minimum. Test-only secret. */
    private static final String SECRET = "test-secret-key-0123456789abcdefghijklmnopqrstuv";
    private static final String OTHER_SECRET = "another-secret-key-0123456789abcdefghijklmnopqrstuv";

    private static final Long USER_ID = 123L;
    private static final String EMAIL = "u@example.com";
    private static final String ROLE = "USER";

    @Test
    void accessTokenParsesWithExpectedClaims() {
        JwtService service = new JwtService(SECRET, 15L, 30L);

        String token = service.issueAccess(USER_ID, EMAIL, ROLE);

        assertEquals(Long.valueOf(USER_ID), service.userId(token));
        assertEquals(ROLE, service.role(token));
        assertEquals("access", service.type(token));
    }

    @Test
    void refreshTokenCarriesTypeAndRememberFlag() {
        JwtService service = new JwtService(SECRET, 15L, 30L);

        String remembered = service.issueRefresh(USER_ID, EMAIL, ROLE, true);
        assertEquals("refresh", service.type(remembered));
        assertTrue(service.remember(remembered));

        String notRemembered = service.issueRefresh(USER_ID, EMAIL, ROLE, false);
        assertEquals("refresh", service.type(notRemembered));
        assertFalse(service.remember(notRemembered));
    }

    @Test
    void tokenParsedWithWrongSecretThrows() {
        JwtService service = new JwtService(SECRET, 15L, 30L);
        JwtService wrongKeyService = new JwtService(OTHER_SECRET, 15L, 30L);

        String token = service.issueAccess(USER_ID, EMAIL, ROLE);

        assertThrows(JwtException.class, () -> wrongKeyService.parse(token));
    }

    @Test
    void tamperedTokenThrows() {
        JwtService service = new JwtService(SECRET, 15L, 30L);
        String token = service.issueAccess(USER_ID, EMAIL, ROLE);

        // Flip one character in the payload segment so the signature no longer matches.
        int middle = token.length() / 2;
        char original = token.charAt(middle);
        char replacement = original == 'X' ? 'Y' : 'X';
        String tampered = token.substring(0, middle) + replacement + token.substring(middle + 1);

        assertThrows(JwtException.class, () -> service.parse(tampered));
    }
}
