package com.neuronix.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * For hosting behind cloudflare/api-worker.js. The public API then only answers the Worker, which proves itself with
 * PROXY_SECRET, and rate limits see the address of the visitor that the Worker reports. /internal has its own token.
 * Without PROXY_SECRET it does nothing.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
class TrustedProxyFilter extends OncePerRequestFilter {

    static final String SECRET_HEADER = "X-Proxy-Secret";
    static final String CLIENT_HEADER = "X-Client-Ip";

    private final byte[] secret;

    TrustedProxyFilter(@Value("${app.proxy-secret}") String secret) {
        this.secret = secret.strip().getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return secret.length == 0 || !request.getRequestURI().startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String received = request.getHeader(SECRET_HEADER);
        if (received == null || !MessageDigest.isEqual(received.getBytes(StandardCharsets.UTF_8), secret)) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        String client = request.getHeader(CLIENT_HEADER);
        chain.doFilter(client == null || client.isBlank() ? request : new HttpServletRequestWrapper(request) {
            @Override
            public String getRemoteAddr() {
                return client;
            }
        }, response);
    }
}
