package com.wfm.integrated.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "wfm.jwt")
public record JwtProperties(
        String secretKey,
        String algorithm,
        long accessTokenExpireMinutes) {}
