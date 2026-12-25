package com.neuronix.security;

import com.neuronix.config.AuthProperties;
import com.neuronix.user.User;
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

    private static final String VERSION = "ver";

    /** @param version must equal the user's current token version */
    public record AccessToken(String id, String email, int version, Instant expiresAt) {
    }

    private final SecretKey secretKey;
    private final AuthProperties properties;

    public JwtService(@Value("${jwt.secret}") String secret, AuthProperties properties) {
        this.secretKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.properties = properties;
    }

    public String generateToken(User user) {
        Instant now = Instant.now();
        return Jwts.builder()
                .id(UUID.randomUUID().toString())
                .subject(user.getEmail())
                .claim(VERSION, user.getTokenVersion())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(properties.accessTtl())))
                .signWith(secretKey)
                .compact();
    }

    /** @throws io.jsonwebtoken.JwtException if the token is forged, malformed or expired */
    public AccessToken parse(String token) {
        Claims claims = Jwts.parser().verifyWith(secretKey).build().parseSignedClaims(token).getPayload();
        Integer version = claims.get(VERSION, Integer.class);
        // Tokens issued before versions existed never match.
        return new AccessToken(claims.getId(), claims.getSubject(), version == null ? -1 : version,
                claims.getExpiration().toInstant());
    }
}
