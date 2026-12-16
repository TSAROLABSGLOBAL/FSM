package com.wfm.integrated.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

class SecuritySupportTest {

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void tenantId_whenNoAuth_returnsDefault() {
        SecurityContextHolder.clearContext();
        assertThat(SecuritySupport.tenantId()).isEqualTo("default");
    }

    @Test
    void userId_whenNoAuth_returnsSystem() {
        SecurityContextHolder.clearContext();
        assertThat(SecuritySupport.userId()).isEqualTo("system");
    }

    @Test
    void principal_whenTokenPrincipalInContext_returnsIt() {
        TokenPrincipal tp = new TokenPrincipal("u1", "alice", "a@wfm.com", "acme", List.of("admin"));
        var auth = new UsernamePasswordAuthenticationToken(tp, null, List.of());
        SecurityContextHolder.getContext().setAuthentication(auth);

        TokenPrincipal result = SecuritySupport.principal();

        assertThat(result.userId()).isEqualTo("u1");
        assertThat(result.tenantId()).isEqualTo("acme");
    }

    @Test
    void principal_whenAuthPrincipalIsNotTokenPrincipal_returnsSystemPrincipal() {
        var auth = new UsernamePasswordAuthenticationToken("some-string-user", null, List.of());
        SecurityContextHolder.getContext().setAuthentication(auth);

        TokenPrincipal result = SecuritySupport.principal();

        assertThat(result.userId()).isEqualTo("system");
        assertThat(result.tenantId()).isEqualTo("default");
    }
}
