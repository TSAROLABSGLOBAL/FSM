package com.wfm.integrated.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Maps {@code tests/unit/test_shared_auth.py} — token create/verify and principal extraction.
 */
class JwtServiceTest {

    private JwtService jwtService;

    @BeforeEach
    void setUp() {
        JwtProperties properties = new JwtProperties("test-secret-key-min-32-chars-long!!", "HS256", 60);
        jwtService = new JwtService(properties);
    }

    @Test
    void createAccessToken_roundTripsClaims() {
        Map<String, Object> claims = Map.of(
                "user_id", "user1",
                "username", "testuser",
                "email", "test@wfm.com",
                "tenant_id", "default",
                "roles", List.of("admin"));

        String token = jwtService.createAccessToken(claims);
        Claims parsed = jwtService.parseToken(token);

        assertThat(token).isNotBlank();
        assertThat(parsed.get("user_id", String.class)).isEqualTo("user1");
        assertThat(parsed.get("username", String.class)).isEqualTo("testuser");
        assertThat(parsed.get("type", String.class)).isEqualTo("access");
    }

    @Test
    void toPrincipal_extractsRoles() {
        Map<String, Object> claims = Map.of(
                "user_id", "user1",
                "username", "testuser",
                "email", "test@wfm.com",
                "tenant_id", "tenant1",
                "roles", List.of("admin", "manager"));
        String token = jwtService.createAccessToken(claims);

        TokenPrincipal principal = jwtService.toPrincipal(jwtService.parseToken(token));

        assertThat(principal.userId()).isEqualTo("user1");
        assertThat(principal.username()).isEqualTo("testuser");
        assertThat(principal.roles()).containsExactly("admin", "manager");
    }

    @Test
    void toPrincipal_missingRoles_defaultsToEmpty() {
        Map<String, Object> claims = Map.of(
                "user_id", "user1",
                "username", "testuser",
                "email", "test@wfm.com",
                "tenant_id", "tenant1");
        String token = jwtService.createAccessToken(claims);

        TokenPrincipal principal = jwtService.toPrincipal(jwtService.parseToken(token));

        assertThat(principal.roles()).isEmpty();
    }

    @Test
    void parseToken_invalidToken_throws() {
        assertThatThrownBy(() -> jwtService.parseToken("not.a.jwt"))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void parseToken_expiredToken_throws() {
        JwtProperties shortLived = new JwtProperties("test-secret-key-min-32-chars-long!!", "HS256", -1);
        JwtService shortJwt = new JwtService(shortLived);
        String token = shortJwt.createAccessToken(Map.of("user_id", "user1"));

        assertThatThrownBy(() -> jwtService.parseToken(token))
                .isInstanceOf(ExpiredJwtException.class);
    }

    @Test
    void expiresInSeconds_matchesConfiguredMinutes() {
        assertThat(jwtService.expiresInSeconds()).isEqualTo(3600L);
    }
}
