package com.neuronix.config;

import com.neuronix.security.SecurityErrorHandler;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** Only Prometheus may read the metrics. It has its own token; a user's access token does not work. */
@Configuration
class MetricsSecurityConfig {

    @Bean
    @Order(2)
    SecurityFilterChain metricsSecurityFilterChain(
            HttpSecurity http, @Value("${app.metrics.token}") String token, SecurityErrorHandler errorHandler)
            throws Exception {
        http
                .securityMatcher("/actuator/prometheus")
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth.anyRequest().access((authentication, context) ->
                        new AuthorizationDecision(isValid(
                                context.getRequest().getHeader(HttpHeaders.AUTHORIZATION), token))))
                .exceptionHandling(exception -> exception
                        .authenticationEntryPoint(errorHandler)
                        .accessDeniedHandler(errorHandler));
        return http.build();
    }

    private static boolean isValid(String header, String token) {
        return header != null && !token.isBlank() && MessageDigest.isEqual(
                header.getBytes(StandardCharsets.UTF_8), ("Bearer " + token).getBytes(StandardCharsets.UTF_8));
    }
}
