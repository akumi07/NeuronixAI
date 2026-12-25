package com.neuronix.session;

import com.neuronix.config.AuthProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import java.time.Duration;

/** The refresh token travels only in this cookie, which JavaScript cannot read. */
@Component
@RequiredArgsConstructor
public class RefreshCookie {

    public static final String NAME = "neuronix_refresh";

    private final AuthProperties properties;

    public String holding(String refreshToken) {
        return build(refreshToken, properties.refreshTtl());
    }

    public String cleared() {
        return build("", Duration.ZERO);
    }

    private String build(String value, Duration maxAge) {
        return ResponseCookie.from(NAME, value)
                .httpOnly(true)
                .secure(properties.cookieSecure())
                .sameSite(properties.cookieSameSite())
                .path("/api/v1/auth")
                .maxAge(maxAge)
                .build()
                .toString();
    }
}
