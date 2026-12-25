package com.neuronix.security;

import com.neuronix.store.ExpiringStore;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;

/** Access tokens that were signed out before they expired. Each one is remembered only until it expires. */
@Service
@RequiredArgsConstructor
public class TokenRevocationService {

    private final ExpiringStore store;

    public void revoke(JwtService.AccessToken token) {
        Duration remaining = Duration.between(Instant.now(), token.expiresAt());
        if (remaining.toMillis() > 0) {
            store.put(storeKey(token), remaining);
        }
    }

    public boolean isRevoked(JwtService.AccessToken token) {
        return store.contains(storeKey(token));
    }

    private static String storeKey(JwtService.AccessToken token) {
        return "revoked:" + token.id();
    }
}
