package com.neuronix.security;

import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Access tokens that were signed out before they expired. Kept in memory, so with several servers or after a
 * restart a signed-out token can live until it expires (15 minutes). Phase 3 moves this to Redis.
 */
@Service
public class TokenRevocationService {

    private final Map<String, Instant> revokedUntil = new ConcurrentHashMap<>();

    public void revoke(JwtService.AccessToken token) {
        Instant now = Instant.now();
        revokedUntil.values().removeIf(expiry -> expiry.isBefore(now));
        revokedUntil.put(token.id(), token.expiresAt());
    }

    public boolean isRevoked(JwtService.AccessToken token) {
        return revokedUntil.containsKey(token.id());
    }
}
