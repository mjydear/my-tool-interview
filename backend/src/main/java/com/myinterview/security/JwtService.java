package com.myinterview.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

@Service
public class JwtService {
    private final SecretKey key;
    private final long accessTtlMinutes;
    private final long rememberTtlDays;

    public JwtService(@Value("${app.jwt.secret}") String secret,
                      @Value("${app.jwt.access-ttl-minutes:15}") long accessTtlMinutes,
                      @Value("${app.jwt.remember-ttl-days:30}") long rememberTtlDays) {
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.accessTtlMinutes = accessTtlMinutes;
        this.rememberTtlDays = rememberTtlDays;
    }

    public String issue(Long userId, String email, String role, boolean remember) {
        return issueAccess(userId, email, role);
    }

    public String issueAccess(Long userId, String email, String role) {
        return build(userId, email, role, "access", accessTtlMinutes * 60_000L);
    }

    public String issueRefresh(Long userId, String email, String role, boolean remember) {
        long ttl = (remember ? rememberTtlDays : 7) * 24 * 60 * 60_000L;
        Instant now = Instant.now();
        return Jwts.builder().subject(String.valueOf(userId)).claim("email", email)
            .claim("role", role).claim("type", "refresh").claim("remember", remember)
            // Refresh rotation must produce a distinct bearer credential even
            // when it happens within the same JWT timestamp second.
            .id(UUID.randomUUID().toString())
            .issuedAt(Date.from(now)).expiration(new Date(now.toEpochMilli() + ttl))
            .signWith(key).compact();
    }

    private String build(Long userId, String email, String role, String type, long ttl) {
        Instant now = Instant.now();
        return Jwts.builder().subject(String.valueOf(userId)).claim("email", email)
            .claim("role", role).claim("type", type).issuedAt(Date.from(now))
            .expiration(new Date(now.toEpochMilli() + ttl))
            .signWith(key).compact();
    }

    public Claims parse(String token) { return Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload(); }
    public Long userId(String token) { return Long.valueOf(parse(token).getSubject()); }
    public String role(String token) { return parse(token).get("role", String.class); }
    public String type(String token) { return parse(token).get("type", String.class); }
    public boolean remember(String token) { return Boolean.TRUE.equals(parse(token).get("remember", Boolean.class)); }
}
