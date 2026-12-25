package com.neuronix.ratelimit;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.time.Duration;
import java.util.function.Function;

@Configuration
@RequiredArgsConstructor
class RateLimitConfig implements WebMvcConfigurer {

    private static final Duration WINDOW = Duration.ofMinutes(1);
    private static final String AUTH = "/api/v1/auth/**";

    private final RateLimiter rateLimiter;
    private final RateLimitProperties limits;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new Limit("auth", limits.auth(), HttpServletRequest::getRemoteAddr, false))
                .addPathPatterns(AUTH)
                .excludePathPatterns("/api/v1/auth/refresh", "/api/v1/auth/logout");
        registry.addInterceptor(new Limit("api", limits.api(), HttpServletRequest::getRemoteUser, false))
                .addPathPatterns("/api/v1/**")
                .excludePathPatterns(AUTH);
        registry.addInterceptor(new Limit("chat", limits.chat(), HttpServletRequest::getRemoteUser, false))
                .addPathPatterns("/api/v1/chat/**", "/api/v1/rag/**");
        registry.addInterceptor(new Limit("uploads", limits.uploads(), HttpServletRequest::getRemoteUser, true))
                .addPathPatterns("/api/v1/documents/**");
    }

    @RequiredArgsConstructor
    private class Limit implements HandlerInterceptor {

        private final String name;
        private final int perMinute;
        private final Function<HttpServletRequest, String> caller;
        private final boolean onlyPost;

        @Override
        public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
            if (!onlyPost || HttpMethod.POST.matches(request.getMethod())) {
                rateLimiter.check(name + ':' + caller.apply(request), perMinute, WINDOW);
            }
            return true;
        }
    }
}
