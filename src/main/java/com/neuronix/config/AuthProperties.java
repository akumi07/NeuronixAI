package com.neuronix.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** @param emailVerificationEnabled when true, new accounts must enter an emailed code before they can sign in */
@ConfigurationProperties("app.auth")
public record AuthProperties(boolean emailVerificationEnabled) {
}
