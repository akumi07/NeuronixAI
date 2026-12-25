package com.neuronix.security;

import com.neuronix.user.User;
import com.neuronix.user.UserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import io.jsonwebtoken.JwtException;

import java.io.IOException;

/**
 * Signs the request in when it carries a valid bearer token. A missing, invalid or revoked token leaves the
 * request anonymous, and {@link SecurityErrorHandler} answers 401 if the endpoint needs a user.
 */
@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(JwtAuthenticationFilter.class);
    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtService jwtService;
    private final UserRepository userRepository;
    private final TokenRevocationService tokenRevocationService;

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith(BEARER_PREFIX)) {
            authenticate(header.substring(BEARER_PREFIX.length()), request);
        }
        filterChain.doFilter(request, response);
    }

    private void authenticate(String token, HttpServletRequest request) {
        try {
            JwtService.AccessToken accessToken = jwtService.parse(token);
            if (tokenRevocationService.isRevoked(accessToken)) {
                return;
            }
            userRepository.findByEmail(accessToken.email())
                    .filter(user -> user.getTokenVersion() == accessToken.version())
                    .ifPresent(user -> signIn(user, request));
        } catch (JwtException | IllegalArgumentException exception) {
            // Only the type: messages can contain parts of the token.
            log.debug("Rejected bearer token: {}", exception.getClass().getSimpleName());
        }
    }

    private static void signIn(User user, HttpServletRequest request) {
        var authentication = new UsernamePasswordAuthenticationToken(
                user.getEmail(), null, AuthorityUtils.createAuthorityList("USER"));
        authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }
}
