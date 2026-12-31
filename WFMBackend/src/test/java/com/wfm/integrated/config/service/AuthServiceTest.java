package com.wfm.integrated.config.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.wfm.integrated.config.web.dto.TokenResponse;
import com.wfm.integrated.config.web.dto.VerifyResponse;
import com.wfm.integrated.security.JwtProperties;
import com.wfm.integrated.security.JwtService;
import com.wfm.integrated.seed.SeedProperties;
import com.wfm.integrated.vendor.domain.TechnicianDocument;
import com.wfm.integrated.vendor.repository.TechnicianRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private TechnicianRepository technicianRepository;

    private AuthService authService;

    @BeforeEach
    void setUp() {
        JwtProperties jwtProperties = new JwtProperties("test-secret-key-min-32-chars-long!!", "HS256", 60);
        JwtService jwtService = new JwtService(jwtProperties);
        SeedProperties seedProperties = new SeedProperties(false, true, "tech123", "docs/out.csv", false, "All");
        authService = new AuthService(jwtService, technicianRepository, seedProperties);
    }

    @Test
    void login_admin_succeeds() {
        TokenResponse response = authService.login("admin", "Admin@2026!");
        assertThat(response.accessToken()).isNotBlank();
        assertThat(response.user().roles()).contains("admin");
    }

    @Test
    void login_invalid_credentials_throws401() {
        assertThatThrownBy(() -> authService.login("admin", "wrong"))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void verify_valid_token_returns_user() {
        TokenResponse login = authService.login("admin", "Admin@2026!");
        VerifyResponse verify = authService.verify(login.accessToken());
        assertThat(verify.valid()).isTrue();
        assertThat(verify.user().username()).isEqualTo("admin");
    }

    @Test
    void verify_blank_token_is_invalid() {
        VerifyResponse verify = authService.verify("  ");
        assertThat(verify.valid()).isFalse();
    }

    @Test
    void login_demoManager_succeeds() {
        TokenResponse response = authService.login("manager@wfm.com", "manager123");
        assertThat(response.user().roles()).contains("manager");
    }

    @Test
    void login_hardcodedDemoTech_isRejectedWhenNotActiveTechnician() {
        when(technicianRepository.findByEmailIgnoreCaseAndStatus("tech@wfm.com", "active"))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.login("tech@wfm.com", "tech123"))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void verify_invalidToken_returnsInvalid() {
        VerifyResponse verify = authService.verify("not.a.valid.jwt");
        assertThat(verify.valid()).isFalse();
    }

    @Test
    void login_seeded_technician_usesPostgres() {
        TechnicianDocument tech = new TechnicianDocument();
        tech.setId("507f1f77bcf86cd799439011");
        tech.setEmail("tech@vendor.seed");
        tech.setName("Marcus Webb");
        tech.setStatus("active");
        when(technicianRepository.findByEmailIgnoreCaseAndStatus("tech@vendor.seed", "active"))
                .thenReturn(Optional.of(tech));

        TokenResponse response = authService.login("tech@vendor.seed", "tech123");
        assertThat(response.user().roles()).contains("technician");
        assertThat(response.user().id()).isEqualTo("507f1f77bcf86cd799439011");
    }
}
