package com.neuronix.agent;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.net.URI;
import java.time.Duration;

/**
 * @param turnTimeout longest time for one answer. Longer than the limit in the ai-service, which can still save its
 *                    progress when it stops by itself
 * @param retryDelay  pause before the second attempt to connect, and twice that before the third
 * @param googleMetadata where Google Cloud gives this server its identity. Set it when the ai-service runs on Cloud Run
 *                       and accepts only signed calls; otherwise leave it out
 */
@ConfigurationProperties("app.ai-service")
public record AiServiceProperties(
        boolean enabled, URI baseUrl, Duration connectTimeout, Duration turnTimeout, Duration retryDelay,
        URI googleMetadata) {
}
