package com.academy.auth;

import com.academy.configuration.AppProperties;
import com.academy.user.User;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class JwtServiceTest {

    private static AppProperties properties(String secret, long expirationMinutes) {
        AppProperties p = new AppProperties();
        p.getJwt().setSecret(secret);
        p.getJwt().setIssuer("test-issuer");
        p.getJwt().setExpirationMinutes(expirationMinutes);
        return p;
    }

    private static final String SECRET =
            "unit-test-secret-key-that-is-long-enough-for-hmac-sha-signing-0123456789";

    @Test
    void rejectsShortSecret() {
        AppProperties p = properties("too-short", 60);
        assertThrows(IllegalStateException.class, () -> new JwtService(p));
    }

    @Test
    void issuesTokenThatParsesToUserId() {
        JwtService service = new JwtService(properties(SECRET, 60));
        User user = new User();
        user.setId(42L);
        user.setEmail("alice@example.com");
        user.setRole("USER");

        JwtService.IssuedToken token = service.issue(user);

        assertNotNull(token.token());
        assertTrue(token.expiresAt().isAfter(java.time.Instant.now()));
        assertEquals(42L, service.parseUserId(token.token()));
    }

    @Test
    void rejectsTokenSignedWithDifferentKey() {
        JwtService issuer = new JwtService(properties(SECRET, 60));
        JwtService verifier = new JwtService(properties(SECRET + "-rotated", 60));
        User user = new User();
        user.setId(7L);
        user.setEmail("bob@example.com");
        user.setRole("USER");

        String token = issuer.issue(user).token();

        assertThrows(JwtException.class, () -> verifier.parseUserId(token));
    }

    @Test
    void rejectsTamperedToken() {
        JwtService service = new JwtService(properties(SECRET, 60));
        User user = new User();
        user.setId(7L);
        user.setEmail("bob@example.com");
        user.setRole("USER");
        String token = service.issue(user).token();
        String parts[] = token.split("\\.");
        String tamperedPayload = parts[1].substring(0, parts[1].length() - 2)
                + (parts[1].endsWith("Aa") ? "Bb" : "Aa");
        String tampered = parts[0] + "." + tamperedPayload + "." + parts[2];

        assertThrows(JwtException.class, () -> service.parseUserId(tampered));
    }

    @Test
    void rejectsExpiredToken() {
        JwtService service = new JwtService(properties(SECRET, -1));
        User user = new User();
        user.setId(9L);
        user.setEmail("expired@example.com");
        user.setRole("USER");
        String token = service.issue(user).token();

        assertThrows(ExpiredJwtException.class, () -> service.parseUserId(token));
    }

    @Test
    void rejectsTokenFromDifferentIssuer() {
        JwtService issuer = new JwtService(properties(SECRET, 60));
        AppProperties other = properties(SECRET, 60);
        other.getJwt().setIssuer("other-issuer");
        JwtService verifier = new JwtService(other);
        User user = new User();
        user.setId(9L);
        user.setEmail("x@example.com");
        user.setRole("USER");

        String token = issuer.issue(user).token();

        assertThrows(JwtException.class, () -> verifier.parseUserId(token));
    }
}
