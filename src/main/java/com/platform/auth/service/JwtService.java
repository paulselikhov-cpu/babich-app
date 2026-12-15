package com.platform.auth.service;

import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.modulith.NamedInterface;
import org.springframework.stereotype.Service;
import javax.crypto.SecretKey;
import java.util.Date;
import java.util.UUID;

@NamedInterface("JwtService")
@Service
@RequiredArgsConstructor
public class JwtService {

    private final JdbcTemplate jdbc;

    @Value("${jwt.secret}")
    private String secret;

    @Value("${jwt.expiration}")
    private long expiration;

    private SecretKey getKey() {
        return Keys.hmacShaKeyFor(secret.getBytes());
    }

    public IssuedToken generateToken(String username) {
        String worldId = worldId();
        String token = Jwts.builder()
                .subject(username)
                .claim("worldId", worldId)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + expiration))
                .signWith(getKey())
                .compact();
        return new IssuedToken(token, worldId);
    }

    public String extractUsername(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(getKey())
                .build()
                .parseSignedClaims(token)
                .getPayload();
        if (!worldId().equals(claims.get("worldId", String.class))) {
            throw new JwtException("Token belongs to a different world");
        }
        return claims.getSubject();
    }

    public String worldId() {
        return jdbc.queryForObject("SELECT world_id FROM world_instance WHERE id = 1", UUID.class)
                .toString();
    }

    public record IssuedToken(String token, String worldId) {}
}
