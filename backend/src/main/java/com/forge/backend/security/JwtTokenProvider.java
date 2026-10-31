package com.forge.backend.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.util.Date;
import java.util.UUID;

@Component
public class JwtTokenProvider {

    private final SecretKey signingKey;
    private final long expirationMs;
    private final long refreshExpirationMs;

    public JwtTokenProvider(
            @Value("${forge.jwt.secret}") String secret,
            @Value("${forge.jwt.expiration-ms}") long expirationMs,
            @Value("${forge.jwt.refresh-expiration-ms}") long refreshExpirationMs) {
        this.signingKey = Keys.hmacShaKeyFor(Decoders.BASE64.decode(secret));
        this.expirationMs = expirationMs;
        this.refreshExpirationMs = refreshExpirationMs;
    }

    public String generateAccessToken(Authentication authentication) {
        UserPrincipal principal = (UserPrincipal) authentication.getPrincipal();
        return generateToken(principal, expirationMs, "access");
    }

    public String generateAccessToken(UserPrincipal principal) {
        return generateToken(principal, expirationMs, "access");
    }

    public String generateRefreshToken(UserPrincipal principal) {
        return generateToken(principal, refreshExpirationMs, "refresh");
    }

    public boolean validateToken(String token) {
        try {
            Claims claims = parseClaims(token);
            String subject = claims.getSubject();
            String username = claims.get("username", String.class);
            UUID.fromString(claims.get("userId", String.class));
            if (subject == null || !subject.equals(username)
                    || claims.get("roles", java.util.List.class) == null
                    || claims.get("tokenType", String.class) == null) {
                return false;
            }
            return true;
        } catch (JwtException | IllegalArgumentException exception) {
            return false;
        }
    }

    public boolean isRefreshToken(String token) {
        return "refresh".equals(parseClaims(token).get("tokenType", String.class));
    }

    public String getUsername(String token) {
        return parseClaims(token).getSubject();
    }

    public UUID getUserId(String token) {
        return UUID.fromString(parseClaims(token).get("userId", String.class));
    }

    private String generateToken(UserPrincipal principal, long durationMs, String tokenType) {
        Date issuedAt = new Date();
        return Jwts.builder()
                .subject(principal.getUsername())
                .claim("userId", principal.getUserId().toString())
                .claim("username", principal.getUsername())
                .claim("roles", principal.getAuthorities().stream()
                        .map(authority -> authority.getAuthority())
                        .toList())
                .claim("tokenType", tokenType)
                .issuedAt(issuedAt)
                .expiration(new Date(issuedAt.getTime() + durationMs))
                .signWith(signingKey)
                .compact();
    }

    private Claims parseClaims(String token) {
        return Jwts.parser()
                .verifyWith(signingKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }
}
