package com.wfm.integrated.config.service;

import com.wfm.integrated.config.web.dto.TokenResponse;
import com.wfm.integrated.config.web.dto.UserResponse;
import com.wfm.integrated.config.web.dto.VerifyResponse;
import com.wfm.integrated.security.JwtService;
import com.wfm.integrated.security.TokenPrincipal;
import com.wfm.integrated.seed.SeedProperties;
import com.wfm.integrated.vendor.domain.TechnicianDocument;
import com.wfm.integrated.vendor.repository.TechnicianRepository;
import io.jsonwebtoken.Claims;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    private static final Set<String> ADMIN_PASSWORDS =
            Set.of("Admin@2026!", "#BPMNModel@2026", "admin", "admin123");

    private final JwtService jwtService;
    private final TechnicianRepository technicianRepository;
    private final SeedProperties seedProperties;

    public AuthService(
            JwtService jwtService, TechnicianRepository technicianRepository, SeedProperties seedProperties) {
        this.jwtService = jwtService;
        this.technicianRepository = technicianRepository;
        this.seedProperties = seedProperties;
    }

    public TokenResponse login(String username, String password) {
        log.info("Login attempt for user: {}", username);
        Optional<UserResponse> user = resolveUser(username, password);
        if (user.isEmpty()) {
            log.warn("Login failed for user: {}", username);
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Incorrect username or password");
        }
        UserResponse resolved = user.get();
        Map<String, Object> claims = Map.of(
                "user_id", resolved.id(),
                "username", resolved.username(),
                "email", resolved.email(),
                "tenant_id", "default",
                "roles", resolved.roles(),
                "first_name", resolved.firstName(),
                "last_name", resolved.lastName());
        String token = jwtService.createAccessToken(claims);
        return new TokenResponse(token, "bearer", jwtService.expiresInSeconds(), resolved);
    }

    public VerifyResponse verify(String token) {
        if (token == null || token.isBlank()) {
            return new VerifyResponse(false, null);
        }
        try {
            Claims claims = jwtService.parseToken(token);
            TokenPrincipal principal = jwtService.toPrincipal(claims);
            UserResponse user = new UserResponse(
                    principal.userId(),
                    principal.username(),
                    principal.email() != null ? principal.email() : principal.username() + "@user",
                    claims.get("first_name", String.class) != null
                            ? claims.get("first_name", String.class)
                            : principal.username(),
                    claims.get("last_name", String.class) != null
                            ? claims.get("last_name", String.class)
                            : "User",
                    principal.roles());
            return new VerifyResponse(true, user);
        } catch (Exception ex) {
            log.debug("Token verification failed: {}", ex.getMessage());
            return new VerifyResponse(false, null);
        }
    }

    private Optional<UserResponse> resolveUser(String username, String password) {
        String normalized = username.strip().toLowerCase();
        if (isAdminLogin(normalized, password)) {
            return Optional.of(adminUser());
        }
        Optional<UserResponse> demo = demoUser(normalized, password);
        if (demo.isPresent()) return demo;
        return seededTechnicianLogin(username, password);
    }

    private boolean isAdminLogin(String normalized, String password) {
        return ("admin".equals(normalized) || "admin@company.com".equals(normalized))
                && ADMIN_PASSWORDS.contains(password);
    }

    private UserResponse adminUser() {
        return new UserResponse(
                "admin-user-id", "admin", "admin@company.com", "Admin", "User", List.of("admin", "superadmin"));
    }

    private Optional<UserResponse> demoUser(String normalized, String password) {
        return switch (normalized) {
            case "admin@wfm.com" -> password.equals("admin123")
                    ? Optional.of(new UserResponse(
                            "admin-user-id",
                            "admin",
                            "admin@wfm.com",
                            "Admin",
                            "User",
                            List.of("admin", "superadmin")))
                    : Optional.empty();
            case "manager@wfm.com" -> password.equals("manager123")
                    ? Optional.of(new UserResponse(
                            "usr_mgr_001", "manager", "manager@wfm.com", "Sarah", "Johnson", List.of("manager")))
                    : Optional.empty();
            default -> Optional.empty();
        };
    }

    private Optional<UserResponse> seededTechnicianLogin(String username, String password) {
        if (!password.equals(seedProperties.technicianPassword())) {
            return Optional.empty();
        }
        String email = username.strip().toLowerCase();
        Optional<TechnicianDocument> tech =
                technicianRepository.findByEmailIgnoreCaseAndStatus(email, "active");
        if (tech.isEmpty()) {
            return Optional.empty();
        }
        TechnicianDocument t = tech.get();
        String name = t.getName() != null ? t.getName().strip() : "Technician";
        String[] parts = name.split("\\s+", 2);
        String first = parts.length > 0 ? parts[0] : "Technician";
        String last = parts.length > 1 ? parts[1] : "User";
        return Optional.of(new UserResponse(t.getId(), email, email, first, last, List.of("technician")));
    }
}
