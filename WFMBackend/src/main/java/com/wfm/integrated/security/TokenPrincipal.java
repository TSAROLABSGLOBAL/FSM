package com.wfm.integrated.security;

import java.util.List;

public record TokenPrincipal(
        String userId, String username, String email, String tenantId, List<String> roles) {}
