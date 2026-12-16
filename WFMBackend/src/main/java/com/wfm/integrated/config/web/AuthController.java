package com.wfm.integrated.config.web;

import com.wfm.integrated.config.service.AuthService;
import com.wfm.integrated.config.web.dto.LoginRequest;
import com.wfm.integrated.config.web.dto.TokenResponse;
import com.wfm.integrated.config.web.dto.VerifyResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping
public class AuthController {

    private static final Logger log = LoggerFactory.getLogger(AuthController.class);

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/auth/login")
    public TokenResponse login(@Valid @RequestBody LoginRequest request) {
        log.debug("POST /auth/login username={}", request.username());
        return authService.login(request.username(), request.password());
    }

    @PostMapping("/auth/verify")
    public VerifyResponse verify(
            HttpServletRequest servletRequest,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization) {
        String token = extractBearer(authorization);
        if (token == null) {
            token = servletRequest.getCookies() != null
                    ? java.util.Arrays.stream(servletRequest.getCookies())
                            .filter(c -> "msal_id_token".equals(c.getName()))
                            .map(jakarta.servlet.http.Cookie::getValue)
                            .findFirst()
                            .orElse(null)
                    : null;
        }
        log.debug("POST /auth/verify tokenPresent={}", token != null && !token.isBlank());
        return authService.verify(token);
    }

    private String extractBearer(String authorization) {
        if (authorization == null || authorization.isBlank()) {
            return null;
        }
        String[] parts = authorization.split(" ", 2);
        if (parts.length == 2 && "bearer".equalsIgnoreCase(parts[0])) {
            return parts[1];
        }
        return null;
    }
}
