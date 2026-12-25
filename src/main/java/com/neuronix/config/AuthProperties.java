package com.neuronix.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * @param emailVerificationEnabled when true, new accounts must enter an emailed code before they can sign in
 * @param cookieSameSite Strict when frontend and API share a site; None (with cookieSecure) when they do not
 */
@ConfigurationProperties("app.auth")
public record AuthProperties(
        boolean emailVerificationEnabled,
        Duration accessTtl,
        Duration refreshTtl,
        boolean cookieSecure,
        String cookieSameSite
) {
}
