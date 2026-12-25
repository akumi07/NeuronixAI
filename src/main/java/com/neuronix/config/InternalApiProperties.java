package com.neuronix.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** @param token shared with the ai-service. While it is blank, the internal API rejects every request. */
@ConfigurationProperties("app.internal")
public record InternalApiProperties(String token) {

    public static final String HEADER = "X-Internal-Token";
    private static final int MIN_LENGTH = 32;

    public InternalApiProperties {
        if (token != null && !token.isBlank() && token.length() < MIN_LENGTH) {
            throw new IllegalArgumentException("INTERNAL_TOKEN must have at least " + MIN_LENGTH + " characters");
        }
    }

    /** Keeps the token out of logs. */
    @Override
    public String toString() {
        return "InternalApiProperties[token=***]";
    }
}
