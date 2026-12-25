package com.neuronix.session;

import com.neuronix.config.AuthProperties;
import com.neuronix.exception.ApiException;
import com.neuronix.exception.SessionExpiredException;
import com.neuronix.security.JwtService;
import com.neuronix.security.SecretHasher;
import com.neuronix.user.User;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * A session is a short access token plus a refresh token that is replaced each time it is used.
 */
@Service
@RequiredArgsConstructor
@Transactional(noRollbackFor = ApiException.class) // ending a stolen session must survive the error
public class SessionService {

    private static final Logger log = LoggerFactory.getLogger(SessionService.class);
    private static final String CONTEXT = "refresh-token";
    /** Two tabs may refresh with the same cookie at the same moment. That is not theft. */
    private static final Duration REUSE_GRACE = Duration.ofSeconds(30);

    private final RefreshTokenRepository tokens;
    private final SecretHasher hasher;
    private final JwtService jwtService;
    private final AuthProperties properties;

    public Session start(User user) {
        tokens.deleteExpired(Instant.now());
        return issue(user, UUID.randomUUID());
    }

    public Session refresh(String refreshToken) {
        Instant now = Instant.now();
        RefreshToken current = tokens.findByTokenHash(hasher.hash(CONTEXT, refreshToken))
                .filter(token -> token.getExpiresAt().isAfter(now))
                .orElseThrow(SessionExpiredException::new);

        if (current.getUsedAt() == null) {
            current.setUsedAt(now);
        } else if (current.getUsedAt().plus(REUSE_GRACE).isBefore(now)) {
            log.warn("Refresh token reused; ended the session of user {}", current.getUser().getId());
            tokens.deleteFamily(current.getFamilyId());
            throw new SessionExpiredException();
        }
        return issue(current.getUser(), current.getFamilyId());
    }

    public void end(String refreshToken) {
        tokens.findByTokenHash(hasher.hash(CONTEXT, refreshToken))
                .ifPresent(token -> tokens.deleteFamily(token.getFamilyId()));
    }

    /** Signs the user out everywhere, at once. */
    public void endAll(User user) {
        user.invalidateAccessTokens();
        tokens.deleteAllOf(user);
    }

    private Session issue(User user, UUID familyId) {
        String refreshToken = hasher.newToken();
        tokens.save(new RefreshToken(user, familyId, hasher.hash(CONTEXT, refreshToken),
                Instant.now().plus(properties.refreshTtl())));
        return new Session(jwtService.generateToken(user), refreshToken);
    }
}
