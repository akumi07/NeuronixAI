package com.neuronix.ratelimit;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.time.Duration;

/** Limits sign-in, registration and one-time code requests per IP address. */
@Configuration
public class AuthRateLimitConfig implements WebMvcConfigurer {

    private final RateLimiter rateLimiter;
    private final int perMinute;

    public AuthRateLimitConfig(RateLimiter rateLimiter, @Value("${app.rate-limit.auth-per-minute}") int perMinute) {
        this.rateLimiter = rateLimiter;
        this.perMinute = perMinute;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
                    @Override
                    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                        rateLimiter.check("auth:" + request.getRemoteAddr(), perMinute, Duration.ofMinutes(1));
                        return true;
                    }
                })
                .addPathPatterns("/api/v1/auth/**")
                .excludePathPatterns("/api/v1/auth/refresh", "/api/v1/auth/logout");
    }
}
