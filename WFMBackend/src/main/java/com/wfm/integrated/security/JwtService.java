package com.wfm.integrated.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.List;
import java.util.Map;
import javax.crypto.SecretKey;
import org.springframework.stereotype.Service;

@Service
public class JwtService {

    private final JwtProperties properties;
    private final SecretKey secretKey;

    public JwtService(JwtProperties properties) {
        this.properties = properties;
        this.secretKey = Keys.hmacShaKeyFor(properties.secretKey().getBytes(StandardCharsets.UTF_8));
    }

    public String createAccessToken(Map<String, Object> claims) {
        Instant now = Instant.now();
        Instant expiry = now.plus(properties.accessTokenExpireMinutes(), ChronoUnit.MINUTES);
        return Jwts.builder()
                .claims(claims)
                .claim("type", "access")
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiry))
                .signWith(secretKey, Jwts.SIG.HS256)
                .compact();
    }

    public Claims parseToken(String token) {
        return Jwts.parser()
                .verifyWith(secretKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    public TokenPrincipal toPrincipal(Claims claims) {
        @SuppressWarnings("unchecked")
        List<String> roles = claims.get("roles", List.class);
        return new TokenPrincipal(
                claims.get("user_id", String.class),
                claims.get("username", String.class),
                claims.get("email", String.class),
                claims.get("tenant_id", String.class),
                roles != null ? roles : List.of());
    }

    public long expiresInSeconds() {
        return properties.accessTokenExpireMinutes() * 60L;
    }
}
