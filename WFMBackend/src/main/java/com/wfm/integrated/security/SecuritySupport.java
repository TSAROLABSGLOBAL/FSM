package com.wfm.integrated.security;

import java.util.List;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

public final class SecuritySupport {

    private SecuritySupport() {}

    public static TokenPrincipal principal() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null) {
            return systemPrincipal();
        }
        if (auth.getPrincipal() instanceof TokenPrincipal tp) {
            return tp;
        }
        return systemPrincipal();
    }

    public static String tenantId() {
        return principal().tenantId() != null ? principal().tenantId() : "default";
    }

    public static String userId() {
        return principal().userId() != null ? principal().userId() : "system";
    }

    private static TokenPrincipal systemPrincipal() {
        return new TokenPrincipal("system", "system", null, "default", List.of("service"));
    }
}
